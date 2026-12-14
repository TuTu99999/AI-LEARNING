import React, { useState, useEffect } from "react";
import { getAllExamParts, createExamPart, updateExamPart, deleteExamPart } from "../../services/adminExamPartService";
import { getAllExams } from "../../services/adminExamService";

const ExamPartsManagement = () => {
  const [examParts, setExamParts] = useState([]);
  const [exams, setExams] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const [editingExamPart, setEditingExamPart] = useState(null);
  const [selectedExamId, setSelectedExamId] = useState(null);

  const [formData, setFormData] = useState({
    examId: "",
    skillType: "READING",
    duration: 0,
  });

  useEffect(() => {
    fetchExams();
  }, []);

  useEffect(() => {
    if (selectedExamId) {
      fetchExamParts();
    }
  }, [selectedExamId]);

  const fetchExams = async () => {
    try {
      const response = await getAllExams(1, 100, "id");
      if (response.code === 200 && response.result) {
        setExams(response.result.items || []);
      }
    } catch (err) {
      console.error("Failed to fetch exams:", err);
    }
  };

  const fetchExamParts = async () => {
    if (!selectedExamId) return;
    
    try {
      setLoading(true);
      const response = await getAllExamParts(selectedExamId);
      if (response.code === 200) {
        setExamParts(response.result || []);
      }
      setError(null);
    } catch (err) {
      setError("Chưa tải được phần thi: " + err.message);
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  const handleOpenModal = (examPart = null) => {
    if (examPart) {
      setEditingExamPart(examPart);
      setFormData({
        examId: examPart.examId || selectedExamId || "",
        skillType: examPart.skillType || "READING",
        duration: examPart.duration || 0,
      });
    } else {
      setEditingExamPart(null);
      setFormData({
        examId: selectedExamId || "",
        skillType: "READING",
        duration: 0,
      });
    }
    setShowModal(true);
  };

  const handleCloseModal = () => {
    setShowModal(false);
    setEditingExamPart(null);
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
      if (editingExamPart) {
        await updateExamPart(editingExamPart.id, formData);
      } else {
        await createExamPart(formData);
      }
      handleCloseModal();
      fetchExamParts();
    } catch (err) {
      setError("Chưa lưu được phần thi: " + err.message);
      console.error(err);
    }
  };

  const handleDelete = async (examPartId) => {
    if (window.confirm("Bạn có chắc muốn xóa phần thi này?")) {
      try {
        await deleteExamPart(examPartId);
        fetchExamParts();
      } catch (err) {
        setError("Chưa xóa được phần thi: " + err.message);
        console.error(err);
      }
    }
  };

  return (
    <div className="admin-page">
      <div className="admin-page-header">
        <h1>Quản lý phần thi</h1>
        <button 
          className="btn-primary" 
          onClick={() => handleOpenModal()}
          disabled={!selectedExamId}
        >
          + Thêm phần thi
        </button>
      </div>

      {error && <div className="error-message">{error}</div>}

      <div className="form-group" style={{ marginBottom: "20px", maxWidth: "400px" }}>
        <label>Chọn đề thi:</label>
        <select
          value={selectedExamId || ""}
          onChange={(e) => setSelectedExamId(e.target.value)}
          style={{ padding: "10px", fontSize: "1rem" }}
        >
          <option value="">-- Chọn đề thi --</option>
          {exams.map((exam) => (
            <option key={exam.id} value={exam.id}>
              {exam.title}
            </option>
          ))}
        </select>
      </div>

      {!selectedExamId ? (
        <div className="empty-state">
          <div className="empty-icon">📋</div>
          <h3>Vui lòng chọn đề thi</h3>
          <p>Chọn đề thi để quản lý các phần thi.</p>
        </div>
      ) : loading ? (
        <div className="loading">Đang tải phần thi…</div>
      ) : examParts.length === 0 ? (
        <div className="empty-state">
          <div className="empty-icon">📋</div>
          <h3>Chưa có phần thi</h3>
          <p>Thêm phần thi để bắt đầu.</p>
        </div>
      ) : (
        <table className="admin-table">
          <thead>
            <tr>
              <th>Mã</th>
              <th>Kỹ năng</th>
              <th>Thời gian (phút)</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {examParts.map((examPart) => (
              <tr key={examPart.id}>
                <td>{examPart.id}</td>
                <td>{examPart.skillType}</td>
                <td>{examPart.duration}</td>
                <td>
                  <div className="action-buttons">
                    <button
                      className="btn-edit"
                      onClick={() => handleOpenModal(examPart)}
                    >
                      Sửa
                    </button>
                    <button
                      className="btn-delete"
                      onClick={() => handleDelete(examPart.id)}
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

      {showModal && (
        <div className="modal-overlay" onClick={handleCloseModal}>
          <div className="modal-content" onClick={(e) => e.stopPropagation()}>
            <h2>{editingExamPart ? "Chỉnh sửa phần thi" : "Thêm phần thi"}</h2>
            <form onSubmit={handleSubmit}>
              <div className="form-group">
                <label>Đề thi *</label>
                <select
                  name="examId"
                  value={formData.examId}
                  onChange={handleInputChange}
                  required
                >
                  <option value="">-- Chọn đề thi --</option>
                  {exams.map((exam) => (
                    <option key={exam.id} value={exam.id}>
                      {exam.title}
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-group">
                <label>Kỹ năng *</label>
                <select
                  name="skillType"
                  value={formData.skillType}
                  onChange={handleInputChange}
                  required
                >
                  <option value="READING">READING</option>
                  <option value="LISTENING">LISTENING</option>
                  <option value="WRITING">WRITING</option>
                  <option value="SPEAKING">SPEAKING</option>
                </select>
              </div>

              <div className="form-group">
                <label>Thời gian (phút)</label>
                <input
                  type="number"
                  name="duration"
                  value={formData.duration}
                  onChange={handleInputChange}
                  min="0"
                />
              </div>

              <div className="form-actions">
                <button type="button" className="btn-secondary" onClick={handleCloseModal}>
                  Hủy
                </button>
                <button type="submit" className="btn-primary">
                  {editingExamPart ? "Cập nhật" : "Tạo mới"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default ExamPartsManagement;
