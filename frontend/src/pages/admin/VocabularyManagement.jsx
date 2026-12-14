import ListPagination from "../../components/layout/ListPagination";
import usePagedList from "../../hooks/usePagedList";
import { useState, useEffect } from "react";
import {
  getAllVocabularyTopics,
  createVocabulary,
  updateVocabulary,
  deleteVocabulary
} from "../../services/vocabularyService";

const VocabularyManagement = () => {
  const [topics, setTopics] = useState([]);
  const [selectedTopic, setSelectedTopic] = useState("");
  const [error, setError] = useState(null);
  const [query, setQuery] = useState("");
  const list = usePagedList(selectedTopic ? "/vocabulary/words/page" : null, { topic: selectedTopic, query });
  const { items: vocabularies, busy: loading } = list;
  const [showModal, setShowModal] = useState(false);
  const [editingVocab, setEditingVocab] = useState(null);

  const [formData, setFormData] = useState({
    word: "",
    meaning: "",
    pronunciation: "",
    example: "",
    topic: "",
  });
  const [audioFile, setAudioFile] = useState(null);
  const [imageFile, setImageFile] = useState(null);
  const [currentAudioUrl, setCurrentAudioUrl] = useState(null);
  const [currentImageUrl, setCurrentImageUrl] = useState(null);
  const [imagePreview, setImagePreview] = useState(null);

  useEffect(() => {
    fetchTopics();
  }, []);

  const fetchTopics = async () => {
    try {
      const response = await getAllVocabularyTopics();
      if (response.code === 200) {
        const shared = (response.result || []).filter(topic => topic.type !== "CHATBOT_QUIZ");
        setTopics(shared);
        setSelectedTopic(current => shared.some(topic => topic.title === current) ? current : shared[0]?.title || "");
      }
    } catch (err) {
      console.error("Error fetching topics:", err);
      setError("Chưa tải được chủ đề");
    }
  };

  const handleOpenModal = (vocab = null) => {
    if (vocab) {
      setEditingVocab(vocab);
      setFormData({
        word: vocab.word || "",
        meaning: vocab.meaning || "",
        pronunciation: vocab.pronunciation || "",
        example: vocab.example || "",
        topic: vocab.topic || "",
      });
      setCurrentAudioUrl(vocab.pronunciationAudioUrl || null);
      setCurrentImageUrl(vocab.imageUrl || null);
    } else {
      setEditingVocab(null);
      setFormData({
        word: "",
        meaning: "",
        pronunciation: "",
        example: "",
        topic: selectedTopic || "",
      });
      setCurrentAudioUrl(null);
      setCurrentImageUrl(null);
    }
    setAudioFile(null);
    setImageFile(null);
    setImagePreview(null);
    setShowModal(true);
  };

  const handleCloseModal = () => {
    setShowModal(false);
    setEditingVocab(null);
    setAudioFile(null);
    setImageFile(null);
    setCurrentAudioUrl(null);
    setCurrentImageUrl(null);
    setImagePreview(null);
  };

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: value,
    }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      const formDataToSend = new FormData();
      formDataToSend.append("data", new Blob([JSON.stringify(formData)], { type: 'application/json' }));
      
      if (audioFile) {
        formDataToSend.append("audioFile", audioFile);
      }
      if (imageFile) {
        formDataToSend.append("imageFile", imageFile);
      }

      if (editingVocab) {
        await updateVocabulary(editingVocab.id, formDataToSend);
      } else {
        await createVocabulary(formDataToSend);
      }
      
      handleCloseModal();
      list.reload();
      fetchTopics();
    } catch (err) {
      setError("Chưa lưu được từ vựng: " + err.message);
      console.error(err);
    }
  };

  const handleDelete = async (vocabId) => {
    if (window.confirm("Bạn có chắc muốn xóa từ vựng này?")) {
      try {
        await deleteVocabulary(vocabId);
        list.reload();
        fetchTopics();
      } catch (err) {
        setError("Chưa xóa được từ vựng: " + err.message);
        console.error(err);
      }
    }
  };

  return (
    <div className="admin-page">
      <div className="admin-page-header">
        <div><h1>Kho từ vựng chung</h1><p className="text-muted small mb-0">Nội dung học theo chủ đề cho tất cả học viên. Từ vựng cá nhân nằm ở menu học tập.</p></div>
        <div style={{ display: "flex", gap: "10px", alignItems: "center" }}>
          <select
            value={selectedTopic}
            onChange={(e) => setSelectedTopic(e.target.value)}
            style={{
              padding: "10px 15px",
              borderRadius: "6px",
              border: "1px solid #ddd",
              fontSize: "14px",
            }}
          >
            {topics.map((topic) => (
              <option key={topic.title} value={topic.title}>
                {topic.title} ({topic.wordCount})
              </option>
            ))}
          </select>
          <button className="btn-primary" onClick={() => handleOpenModal()}>
            + Thêm từ vựng
          </button>
        </div>
      </div>

      {(error || list.error) && <div className="error-message">{error || list.error}<button onClick={list.reload}>Thử lại</button></div>}
      <input className="form-control mb-3" aria-label="Tìm từ vựng" placeholder="Tìm từ hoặc nghĩa trong chủ đề…" value={query} onChange={event => setQuery(event.target.value)} />

      {loading ? (
        <div className="loading">Đang tải…</div>
      ) : vocabularies.length === 0 ? (
        <div className="empty-state">
          <div className="empty-icon">📚</div>
          <h3>Chưa có từ vựng</h3>
          <p>Thêm từ vựng đầu tiên.</p>
        </div>
      ) : (
        <table className="admin-table">
          <thead>
            <tr>
              <th>Từ / Cụm từ</th>
              <th>Nghĩa</th>
              <th>Phiên âm</th>
              <th>Ví dụ</th>
              <th>Ảnh / Âm thanh</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {vocabularies.map((vocab) => (
              <tr key={vocab.id}>
                <td><strong>{vocab.word}</strong></td>
                <td>{vocab.meaning}</td>
                <td style={{ fontStyle: "italic", color: "#666" }}>
                  {vocab.pronunciation || "-"}
                </td>
                <td style={{ fontSize: "13px" }}>
                  {vocab.example || "-"}
                </td>
                <td>
                  {vocab.pronunciationAudioUrl && <span title="Audio">🔊 </span>}
                  {vocab.imageUrl && <span title="Ảnh">🖼️</span>}
                </td>
                <td>
                  <div className="action-buttons">
                    <button
                      className="btn-edit"
                      onClick={() => handleOpenModal(vocab)}
                    >
                      Sửa
                    </button>
                    <button
                      className="btn-delete"
                      onClick={() => handleDelete(vocab.id)}
                    >
                      Xóa
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <ListPagination total={list.totalElements} page={list.page} size={list.size} onPage={list.setPage} onSize={list.setSize} busy={loading} />
      {showModal && (
        <div className="modal-overlay" onClick={handleCloseModal}>
          <div className="modal-content" onClick={(e) => e.stopPropagation()}>
            <h2>{editingVocab ? "Chỉnh sửa từ vựng" : "Thêm từ vựng"}</h2>
            <form onSubmit={handleSubmit}>
              <div className="form-group">
                <label>Từ / Cụm từ *</label>
                <input
                  type="text"
                  name="word"
                  value={formData.word}
                  onChange={handleInputChange}
                  required
                />
              </div>

              <div className="form-group">
                <label>Nghĩa tiếng Việt *</label>
                <input
                  type="text"
                  name="meaning"
                  value={formData.meaning}
                  onChange={handleInputChange}
                  required
                />
              </div>

              <div className="form-group">
                <label>Chủ đề *</label>
                <input
                  type="text"
                  name="topic"
                  value={formData.topic}
                  onChange={handleInputChange}
                  required
                />
              </div>

              <div className="form-group">
                <label>Phiên âm (IPA)</label>
                <input
                  type="text"
                  name="pronunciation"
                  value={formData.pronunciation}
                  onChange={handleInputChange}
                  placeholder="/ɪnˈvaɪrənmənt/"
                />
              </div>

              <div className="form-group">
                <label>Ví dụ</label>
                <textarea
                  name="example"
                  value={formData.example}
                  onChange={handleInputChange}
                  rows="3"
                />
              </div>

              <div className="form-group">
                <label>
                  Tệp âm thanh {currentAudioUrl ? "(Không bắt buộc; để trống để giữ bản hiện tại)" : ""}
                </label>
                <input
                  type="file"
                  accept="audio/*"
                  onChange={(e) => setAudioFile(e.target.files[0])}
                />
                {currentAudioUrl && !audioFile && (
                  <div style={{ marginTop: '10px', padding: '10px', backgroundColor: '#f0f9ff', borderRadius: '6px', border: '1px solid #bae6fd' }}>
                    <p style={{ margin: '0 0 8px 0', fontSize: '13px', color: '#0c4a6e' }}>
                      🔊 Current Audio:
                    </p>
                    <audio controls src={currentAudioUrl} style={{ width: '100%', maxWidth: '400px' }} />
                    <p style={{ margin: '8px 0 0 0', fontSize: '12px', color: '#64748b' }}>
                      Tải tệp mới để thay âm thanh hiện tại
                    </p>
                  </div>
                )}
                {audioFile && (
                  <p style={{ marginTop: '8px', color: '#059669', fontSize: '13px' }}>
                    ✓ New audio selected: {audioFile.name}
                  </p>
                )}
              </div>

              <div className="form-group">
                <label>
                  Tệp ảnh {currentImageUrl ? "(Không bắt buộc; để trống để giữ bản hiện tại)" : ""}
                </label>
                <input
                  type="file"
                  accept="image/*"
                  onChange={(e) => {
                    const file = e.target.files[0];
                    if (file) {
                      setImageFile(file);
                      const reader = new FileReader();
                      reader.onloadend = () => {
                        setImagePreview(reader.result);
                      };
                      reader.readAsDataURL(file);
                    }
                  }}
                />
                {currentImageUrl && !imageFile && (
                  <div style={{ marginTop: '10px', padding: '10px', backgroundColor: '#f0fdf4', borderRadius: '6px', border: '1px solid #86efac' }}>
                    <p style={{ margin: '0 0 8px 0', fontSize: '13px', color: '#166534' }}>
                      📸 Current Image:
                    </p>
                    <img
                      src={currentImageUrl}
                      alt="Current"
                      style={{ maxWidth: '200px', maxHeight: '150px', objectFit: 'contain', borderRadius: '6px', border: '1px solid #d1d5db' }}
                    />
                    <p style={{ margin: '8px 0 0 0', fontSize: '12px', color: '#64748b' }}>
                      Tải tệp mới để thay ảnh hiện tại
                    </p>
                  </div>
                )}
                {imageFile && imagePreview && (
                  <div style={{ marginTop: '10px' }}>
                    <p style={{ marginBottom: '8px', color: '#059669', fontSize: '13px' }}>
                      ✓ New image selected:
                    </p>
                    <img
                      src={imagePreview}
                      alt="Preview"
                      style={{ maxWidth: '200px', maxHeight: '150px', objectFit: 'contain', borderRadius: '6px', border: '2px solid #059669' }}
                    />
                  </div>
                )}
              </div>

              <div className="form-actions">
                <button type="button" className="btn-secondary" onClick={handleCloseModal}>
                  Hủy
                </button>
                <button type="submit" className="btn-primary">
                  {editingVocab ? "Cập nhật" : "Tạo mới"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default VocabularyManagement;
