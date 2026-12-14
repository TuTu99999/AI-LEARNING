import ListPagination from "../../components/layout/ListPagination";
import usePagedList from "../../hooks/usePagedList";
import { useState, useEffect } from 'react';
import { Container, Row, Col, Badge, Button, Spinner } from 'react-bootstrap';
import { FiBook, FiVolume2, FiArrowLeft, FiArrowRight, FiRotateCw, FiCheck } from 'react-icons/fi';
import { Link, useParams, useNavigate } from 'react-router-dom';
import LearningHeader from '../../components/layout/LearningHeader';
import { BookOpen, Layers } from 'react-feather';
import { getAllVocabularyTopics } from '../../services/vocabularyService';
import { useAlert } from '../../context/AlertContext';
import '../../styles/VocabularyPage.css';

const VocabularyPage = () => {
  const { topicName } = useParams();
  const navigate = useNavigate();
  const { showError, showSuccess } = useAlert();
  
  const [topics, setTopics] = useState([]);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [isFlipped, setIsFlipped] = useState(false);
  const [topicsLoading, setLoading] = useState(true);
  const [selectedTopic, setSelectedTopic] = useState(topicName || '');
  const list = usePagedList(selectedTopic ? '/vocabulary/words/page' : null, { topic: selectedTopic });
  const vocabularies = list.items;
  const loading = topicsLoading || list.busy;
  const [masteredWords, setMasteredWords] = useState(new Set());

  // Fetch topics on mount
  useEffect(() => {
    fetchTopics();
    // Topics load once; choosing a topic only fetches its current word page.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (topicName) setSelectedTopic(topicName);
    setCurrentIndex(0); setIsFlipped(false);
  }, [topicName]);

  const fetchTopics = async () => {
    try {
      const response = await getAllVocabularyTopics();
      if (response.code === 200) {
        const sharedTopics = (response.result || []).filter(topic => topic.type !== 'CHATBOT_QUIZ');
        setTopics(sharedTopics);
        if (!selectedTopic && sharedTopics.length > 0) {
          setSelectedTopic(sharedTopics[0].title);
        }
        setLoading(false);
      }
    } catch (err) {
      console.error('Error fetching topics:', err);
      showError('Không thể tải danh sách chủ đề. Vui lòng thử lại!');
      setLoading(false);
    }
  };

  const handleTopicChange = (topic) => {
    setCurrentIndex(0); setIsFlipped(false);
    setSelectedTopic(topic);
    navigate(`/vocabulary/${encodeURIComponent(topic)}`);
  };

  const handleFlip = () => {
    setIsFlipped(!isFlipped);
  };

  const handleNext = () => {
    if (currentIndex < vocabularies.length - 1) {
      setCurrentIndex(currentIndex + 1);
      setIsFlipped(false);
    } else if (list.page < list.totalPages) { list.setPage(list.page + 1); setCurrentIndex(0); setIsFlipped(false); }
  };

  const handlePrevious = () => {
    if (currentIndex > 0) {
      setCurrentIndex(currentIndex - 1);
      setIsFlipped(false);
    } else if (list.page > 1) { list.setPage(list.page - 1); setCurrentIndex(list.size - 1); setIsFlipped(false); }
  };

  const handlePlayAudio = (audioUrl) => {
    if (audioUrl) {
      const audio = new Audio(audioUrl);
      audio.play().catch(err => console.error('Error playing audio:', err));
    }
  };

  const handleMarkAsMastered = () => {
    if (currentVocab) {
      setMasteredWords(prev => new Set([...prev, currentVocab.id]));
      showSuccess(`Đã đánh dấu "${currentVocab.word}" là đã thuộc!`, 2000);
      // Auto advance to next word after marking as mastered
      setTimeout(() => {
        if (currentIndex < vocabularies.length - 1) {
          handleNext();
        }
      }, 500);
    }
  };

  const currentVocab = vocabularies[Math.min(currentIndex, vocabularies.length - 1)];
  const currentTopicInfo = topics.find(t => t.title === selectedTopic);

  if (loading && vocabularies.length === 0) {
    return (
      <Container className="py-5 text-center">
        <Spinner animation="border" variant="primary" />
        <p className="mt-3">Đang tải từ vựng...</p>
      </Container>
    );
  }

  return (
    <main className="learning-page vocabulary-learning-page">
      <LearningHeader title="Góc từ vựng của bạn" label="Từ vựng" icon={BookOpen} subtitle="Quản lý từ đã lưu, ôn tập và khám phá chủ đề mới."><Button as={Link} to="/notebook?tab=vocabulary" variant="outline-primary"><BookOpen size={16} />Từ vựng của tôi</Button><Button as={Link} to="/review"><Layers size={16} />Ôn ngắt quãng</Button></LearningHeader>

      {/* Topic Selector */}
      <div className="mb-4">
        <h5 className="fw-bold mb-3"><FiBook className="me-2" />Chọn chủ đề học tập</h5>
        <div className="topic-grid">
          {topics.map((topic) => (
            <div
              key={topic.title}
              className={`topic-card ${selectedTopic === topic.title ? 'active' : ''}`}
              onClick={() => handleTopicChange(topic.title)}
            >
              <div
                className="topic-card-header"
                style={{ background: topic.gradient }}
              >
                <FiBook size={28} style={{ color: topic.iconColor || '#fff' }} />
                <Badge bg="light" text="dark" className="mt-2">
                  {topic.wordCount} từ
                </Badge>
              </div>
              <div className="topic-card-body">
                <h6 className="mb-0">{topic.title}</h6>
              </div>
            </div>
          ))}
        </div>
      </div>

      {vocabularies.length === 0 && !loading && (
        <div className="text-center py-5">
          <FiBook size={64} className="text-muted mb-3" />
          <h5 className="text-muted">Chưa có từ vựng nào trong chủ đề này.</h5>
        </div>
      )}

      {vocabularies.length > 0 && (
        <>
          {/* Progress */}
          <div className="vocabulary-progress mb-4">
            <div className="d-flex justify-content-between align-items-center mb-3">
              <div>
                <h5 className="mb-1 fw-bold">{selectedTopic}</h5>
                <span className="text-muted">Từ {(list.page - 1) * list.size + currentIndex + 1} / {list.totalElements}</span>
              </div>
              <Badge bg="success" className="px-3 py-2" style={{ fontSize: '1rem' }}>
                <FiCheck className="me-1" />
                {masteredWords.size} đã thuộc
              </Badge>
            </div>
            <div className="custom-progress">
              <div
                className="custom-progress-bar"
                style={{
                  width: `${(((list.page - 1) * list.size + currentIndex + 1) / list.totalElements) * 100}%`,
                  background: currentTopicInfo?.gradient || 'linear-gradient(135deg, #667eea 0%, #764ba2 100%)'
                }}
              ></div>
            </div>
          </div>

          {/* Flashcard */}
          <Row className="justify-content-center mb-4">
            <Col md={10} lg={8} xl={6}>
              <div className="flashcard-wrapper">
                <div 
                  className={`flashcard ${isFlipped ? 'is-flipped' : ''} ${masteredWords.has(currentVocab?.id) ? 'mastered' : ''}`}
                  onClick={handleFlip}
                >
                  {/* Front Side */}
                  <div className="flashcard-face flashcard-front">
                    <div className="flashcard-content">
                      <h1 className="flashcard-word">
                        {currentVocab?.word}
                      </h1>
                      {currentVocab?.pronunciation && (
                        <p className="flashcard-pronunciation">
                          {currentVocab.pronunciation}
                        </p>
                      )}
                      {currentVocab?.pronunciationAudioUrl && (
                        <Button
                          variant="primary"
                          className="audio-button"
                          onClick={(e) => {
                            e.stopPropagation();
                            handlePlayAudio(currentVocab.pronunciationAudioUrl);
                          }}
                        >
                          <FiVolume2 size={24} />
                        </Button>
                      )}
                    </div>
                    <div className="flashcard-hint">
                      <Badge bg="primary" className="px-3 py-2">
                        Nhấn để xem nghĩa
                      </Badge>
                    </div>
                  </div>

                  {/* Back Side */}
                  <div className="flashcard-face flashcard-back">
                    <div className="flashcard-content">
                      <div className="flashcard-meaning-section">            
                        <h2 className="flashcard-meaning">
                          {currentVocab?.meaning}
                        </h2>
                      </div>
                      {currentVocab?.example && (
                        <div className="flashcard-example-section">
                          <p className="flashcard-example">
                            &quot;{currentVocab.example}&quot;
                          </p>
                        </div>
                      )}
                    </div>
                    <div className="flashcard-hint">
                      <Badge bg="light" text="dark" className="px-3 py-2">
                        👆 Click để xem từ
                      </Badge>
                    </div>
                  </div>
                </div>
              </div>
            </Col>
          </Row>

          {/* Navigation */}
          <Row className="justify-content-center">
            <Col md={10} lg={8} xl={6}>
              <div className="flashcard-controls">
                <Button
                  variant="outline-secondary"
                  disabled={list.page === 1 && currentIndex === 0}
                  onClick={handlePrevious}
                  className="control-btn"
                  size="lg"
                >
                  <FiArrowLeft size={20} className="me-2" />
                  Trước
                </Button>

                <div className="d-flex gap-2">
                  <Button
                    variant="outline-primary"
                    onClick={handleFlip}
                    className="control-btn"
                    size="lg"
                  >
                    <FiRotateCw size={20} className="me-2" />
                    Lật thẻ
                  </Button>

                  <Button
                    variant={masteredWords.has(currentVocab?.id) ? "success" : "outline-success"}
                    onClick={handleMarkAsMastered}
                    className="control-btn"
                    size="lg"
                    disabled={masteredWords.has(currentVocab?.id)}
                  >
                    <FiCheck size={20} className="me-2" />
                    {masteredWords.has(currentVocab?.id) ? 'Đã thuộc' : 'Đánh dấu đã thuộc'}
                  </Button>
                </div>

                <Button
                  variant="outline-secondary"
                  disabled={list.page === list.totalPages && currentIndex === vocabularies.length - 1}
                  onClick={handleNext}
                  className="control-btn"
                  size="lg"
                >
                  Sau
                  <FiArrowRight size={20} className="ms-2" />
                </Button>
              </div>
            </Col>
          </Row>
        </>
      )}
      {list.error && <div role="alert">{list.error}<Button onClick={list.reload}>Thử lại</Button></div>}
      {selectedTopic && <ListPagination total={list.totalElements} page={list.page} size={list.size} busy={list.busy} onPage={page => { list.setPage(page); setCurrentIndex(0); setIsFlipped(false); }} />}
    </main>
  );
};

export default VocabularyPage;
