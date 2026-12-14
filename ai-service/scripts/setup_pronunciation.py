"""Download pinned ONNX assets; inference never downloads models implicitly."""
from pathlib import Path
from huggingface_hub import hf_hub_download

REPOSITORY = "onnx-community/wav2vec2-ljspeech-gruut-ONNX"
REVISION = "263beb019ab71cb258a97a35b0e10db9a4ddb670"
DIRECTORY = Path(__file__).resolve().parents[1] / "models/pronunciation"

if __name__ == "__main__":
    for filename in ("onnx/model_q4.onnx", "vocab.json", "config.json", "preprocessor_config.json"):
        path = hf_hub_download(REPOSITORY, filename, revision=REVISION, local_dir=DIRECTORY)
        print(f"Ready: {Path(path).name}", flush=True)
