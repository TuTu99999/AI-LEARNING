"""Application dependency container and corpus/index lifecycle."""

from __future__ import annotations

import hashlib
import json

from .config import Settings
from .corpora import (
    anchor_documents,
    load_anchor_examples,
    load_error_guidance,
    load_question_items,
    load_rubric_documents,
)
from .embedding import OnnxEmbedder
from .llm import LlmClient
from .conversation.client import ConversationLlmClient
from .retrieval.context_builder import ContextBuilder
from .retrieval.hybrid import HybridRetriever
from .transcription import Transcriber
from .vector_store import FaissStore


class Runtime:
    def __init__(self, settings: Settings) -> None:
        self.settings = settings
        self.embedder = OnnxEmbedder(
            model_name=settings.embedding_model,
            dimension=settings.embedding_dimension,
            batch_size=settings.embedding_batch_size,
            threads=settings.embedding_threads,
            cache_path=settings.embedding_cache_path,
        )
        self.speaking_store = FaissStore(
            settings.index_prefix("faiss_speaking"), self.embedder
        )
        self.writing_store = FaissStore(
            settings.index_prefix("faiss_writing"), self.embedder
        )
        self.question_store = FaissStore(
            settings.index_prefix("faiss_speaking_questions"), self.embedder
        )
        self.writing_knowledge_store = FaissStore(
            settings.index_prefix("faiss_writing_knowledge"), self.embedder
        )
        self.speaking_knowledge_store = FaissStore(
            settings.index_prefix("faiss_speaking_knowledge"), self.embedder
        )
        self.llm = LlmClient(settings)
        self.conversation_llm = ConversationLlmClient(settings)
        self.transcriber = Transcriber(settings)
        self.speaking_examples: list[dict] = []
        self.writing_examples: list[dict] = []
        self.question_items: list[dict] = []
        self.question_bank_version = "unknown"
        self.writing_retriever: HybridRetriever | None = None
        self.speaking_retriever: HybridRetriever | None = None

    def initialize(self) -> None:
        self.speaking_examples, self.writing_examples = load_anchor_examples(
            self.settings.rag_examples_path
        )
        self.question_items, self.question_bank_version = load_question_items(
            self.settings.question_bank_path
        )
        self._ensure_anchor_store(
            self.speaking_store,
            self.speaking_examples,
            self._corpus_version("speaking", self.speaking_examples),
        )
        self._ensure_anchor_store(
            self.writing_store,
            self.writing_examples,
            self._corpus_version("writing", self.writing_examples),
        )
        self._initialize_writing_retriever()
        self._initialize_speaking_retriever()
        self._ensure_question_store()
        self._prewarm()

    def _prewarm(self) -> None:
        if self.settings.prewarm_embedding:
            self.embedder.encode(["IELTS scoring service warmup"])
        if self.settings.prewarm_provider:
            self.llm.prewarm()
        if self.settings.prewarm_speech:
            self.transcriber.prewarm()
            from .speaking.phonemes import prewarm_phoneme_model

            prewarm_phoneme_model()

    def _initialize_writing_retriever(self) -> None:
        rubric_documents = load_rubric_documents(
            self.settings.rubric_documents_path,
            skill="writing",
        )
        guidance_documents = load_error_guidance(
            self.settings.writing_error_guidance_path,
            skill="writing",
        )
        knowledge_documents = rubric_documents + guidance_documents
        knowledge_version = self._corpus_version(
            "writing-knowledge",
            [
                {
                    "document_id": document.document_id,
                    "text": document.text,
                    "metadata": document.metadata,
                }
                for document in knowledge_documents
            ],
        )
        if not self.writing_knowledge_store.load(
            expected_count=len(knowledge_documents),
            expected_corpus_version=knowledge_version,
        ):
            self.writing_knowledge_store.rebuild(
                texts=[document.search_text for document in knowledge_documents],
                examples=[document.payload for document in knowledge_documents],
                metadata=[document.metadata for document in knowledge_documents],
                corpus_version=knowledge_version,
            )
        all_documents = anchor_documents(self.writing_examples) + knowledge_documents
        self.writing_retriever = HybridRetriever(
            documents=all_documents,
            vector_stores=(self.writing_store, self.writing_knowledge_store),
            context_builder=ContextBuilder(
                token_budget=self.settings.retrieval_context_token_budget
            ),
            rank_constant=self.settings.retrieval_rrf_constant,
        )

    def _initialize_speaking_retriever(self) -> None:
        rubric_documents = load_rubric_documents(
            self.settings.rubric_documents_path,
            skill="speaking",
        )
        guidance_documents = load_error_guidance(
            self.settings.speaking_error_guidance_path,
            skill="speaking",
        )
        knowledge_documents = rubric_documents + guidance_documents
        knowledge_version = self._corpus_version(
            "speaking-knowledge",
            [
                {
                    "document_id": document.document_id,
                    "text": document.text,
                    "metadata": document.metadata,
                }
                for document in knowledge_documents
            ],
        )
        if not self.speaking_knowledge_store.load(
            expected_count=len(knowledge_documents),
            expected_corpus_version=knowledge_version,
        ):
            self.speaking_knowledge_store.rebuild(
                texts=[document.search_text for document in knowledge_documents],
                examples=[document.payload for document in knowledge_documents],
                metadata=[document.metadata for document in knowledge_documents],
                corpus_version=knowledge_version,
            )
        all_documents = anchor_documents(self.speaking_examples) + knowledge_documents
        self.speaking_retriever = HybridRetriever(
            documents=all_documents,
            vector_stores=(self.speaking_store, self.speaking_knowledge_store),
            context_builder=ContextBuilder(
                token_budget=self.settings.retrieval_context_token_budget
            ),
            rank_constant=self.settings.retrieval_rrf_constant,
        )

    def _ensure_anchor_store(
        self, store: FaissStore, examples: list[dict], corpus_version: str
    ) -> None:
        if store.load(
            expected_count=len(examples),
            expected_corpus_version=corpus_version,
        ):
            print(f"Loaded {len(examples)} vectors from {store.prefix.name}")
            return
        print(f"Rebuilding {store.prefix.name} with ONNX embeddings")
        store.rebuild(
            texts=[item["text"] for item in examples],
            examples=[item["evaluation"] for item in examples],
            metadata=[item["metadata"] for item in examples],
            corpus_version=corpus_version,
        )

    def _ensure_question_store(self) -> None:
        corpus_version = self._corpus_version(
            f"questions-{self.question_bank_version}", self.question_items
        )
        if self.question_store.load(
            expected_count=len(self.question_items),
            expected_corpus_version=corpus_version,
        ):
            print(
                f"Loaded {len(self.question_items)} vectors from "
                f"{self.question_store.prefix.name}"
            )
            return
        print(f"Rebuilding {self.question_store.prefix.name} with ONNX embeddings")
        self.question_store.rebuild(
            texts=[item["embedding_text"] for item in self.question_items],
            examples=[
                {"id": item["id"], "question": item["text"]}
                for item in self.question_items
            ],
            metadata=[item["metadata"] for item in self.question_items],
            corpus_version=corpus_version,
        )

    def reload(self) -> None:
        self.speaking_examples, self.writing_examples = load_anchor_examples(
            self.settings.rag_examples_path
        )
        self._rebuild_anchor_store(
            self.speaking_store,
            self.speaking_examples,
            self._corpus_version("speaking", self.speaking_examples),
        )
        self._rebuild_anchor_store(
            self.writing_store,
            self.writing_examples,
            self._corpus_version("writing", self.writing_examples),
        )
        self._initialize_writing_retriever()
        self._initialize_speaking_retriever()
        self.question_items, self.question_bank_version = load_question_items(
            self.settings.question_bank_path
        )
        self.question_store.rebuild(
            texts=[item["embedding_text"] for item in self.question_items],
            examples=[
                {"id": item["id"], "question": item["text"]}
                for item in self.question_items
            ],
            metadata=[item["metadata"] for item in self.question_items],
            corpus_version=self._corpus_version(
                f"questions-{self.question_bank_version}", self.question_items
            ),
        )

    @staticmethod
    def _corpus_version(name: str, values: list[dict]) -> str:
        serialized = json.dumps(
            values, ensure_ascii=False, sort_keys=True, separators=(",", ":")
        ).encode("utf-8")
        return f"{name}-{hashlib.sha256(serialized).hexdigest()[:16]}"

    @staticmethod
    def _rebuild_anchor_store(
        store: FaissStore, examples: list[dict], corpus_version: str
    ) -> None:
        store.rebuild(
            texts=[item["text"] for item in examples],
            examples=[item["evaluation"] for item in examples],
            metadata=[item["metadata"] for item in examples],
            corpus_version=corpus_version,
        )
