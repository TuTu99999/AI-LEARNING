import React, { useState, useEffect } from "react";
import { getAllExams, createExam, updateExam, deleteExam } from "../../services/adminExamService";

const ExamsManagement = () => {
  const [exams, setExams] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const [editingExam, setEditingExam] = useState(null);
  const [pageNo, setPageNo] = useState(1);
  const [totalPages, setTotalPages] = useState(1);

  const [formData, setFormData] = useState({
    title: "",
    description: "",
    totalDuration: 0,
  });
  const [imageFile, setImageFile] = useState(null);
  const [imagePreview, setImagePreview] = useState(null);

  useEffect(() => {
    fetchExams();
  }, [pageNo]);

  const fetchExams = async () => {
    try {
      setLoading(true);
      const response = await getAllExams(pageNo, 20, "id");
      if (response.code === 200 && response.result) {
        setExams(response.result.items || []);
        setTotalPages(response.result.totalPage || 1);
      }
      setError(null);
    } catch (err) {
      setError("Chưa tải được đề thi: " + err.message);
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  const handleOpenModal = (exam = null) => {
    if (exam) {
      setEditingExam(exam);
      setFormData({
        title: exam.title || "",
        description: exam.description || "",
        totalDuration: exam.totalDuration || 0,
      });
      setImagePreview(exam.imageUrl || null);
    } else {
      setEditingExam(null);
      setFormData({
        title: "",
        description: "",
        totalDuration: 0,
      });
      setImagePreview(null);
    }
    setImageFile(null);
    setShowModal(true);
  };

  const handleCloseModal = () => {
    setShowModal(false);
    setEditingExam(null);
    setImageFile(null);
    setImagePreview(null);
  };

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: value,
    }));
  };

  const handleImageChange = (e) => {
    const file = e.target.files[0];
    if (file) {
      setImageFile(file);
      // Tạo preview URL
      const reader = new FileReader();
      reader.onloadend = () => {
        setImagePreview(reader.result);
      };
      reader.readAsDataURL(file);
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editingExam) {
        await updateExam(editingExam.id, formData, imageFile);
      } else {
        await createExam(formData, imageFile);
      }
      handleCloseModal();
      fetchExams();
    } catch (err) {
      setError("Chưa lưu được đề thi: " + err.message);
      console.error(err);
    }
  };

  const handleDelete = async (examId) => {
    if (window.confirm("Bạn có chắc muốn xóa đề thi này?")) {
      try {
        await deleteExam(examId);
        fetchExams();
      } catch (err) {
        setError("Chưa xóa được đề thi: " + err.message);
        console.error(err);
      }
    }
  };

  if (loading) {
    return <div className="loading">Đang tải đề thi…</div>;
  }

  return (
    <div className="admin-page">
      <div className="admin-page-header">
        <h1>Quản lý đề thi</h1>
        <button className="btn-primary" onClick={() => handleOpenModal()}>
          + Thêm đề thi
        </button>
      </div>

      {error && <div className="error-message">{error}</div>}

      {exams.length === 0 ? (
        <div className="empty-state">
          <div className="empty-icon">📝</div>
          <h3>Chưa có đề thi</h3>
          <p>Thêm đề thi để bắt đầu.</p>
        </div>
      ) : (
        <>
          <table className="admin-table">
            <thead>
              <tr>
                <th>Mã</th>
                <th>Ảnh</th>
                <th>Tiêu đề</th>
                <th>Mô tả</th>
                <th>Tổng thời gian (phút)</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {exams.map((exam) => (
                <tr key={exam.id}>
                  <td>{exam.id}</td>
                  <td>
                    {exam.imageUrl ? (
                      <img src={exam.imageUrl} alt={exam.title} style={{width: '60px', height: '60px', objectFit: 'cover', borderRadius: '4px'}} />
                    ) : (
                      <span>Chưa có ảnh</span>
                    )}
                  </td>
                  <td>{exam.title}</td>
                  <td>{exam.description}</td>
                  <td>{exam.totalDuration}</td>
                  <td>
                    <div className="action-buttons">
                      <button
                        className="btn-edit"
                        onClick={() => handleOpenModal(exam)}
                      >
                        Sửa
                      </button>
                      <button
                        className="btn-delete"
                        onClick={() => handleDelete(exam.id)}
                      >
                        Xóa
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          <div className="pagination">
            <button
              disabled={pageNo === 1}
              onClick={() => setPageNo((prev) => prev - 1)}
            >
              Trang trước
            </button>
            <span>
              Trang {pageNo} / {totalPages}
            </span>
            <button
              disabled={pageNo >= totalPages}
              onClick={() => setPageNo((prev) => prev + 1)}
            >
              Trang sau
            </button>
          </div>
        </>
      )}

      {showModal && (
        <div className="modal-overlay" onClick={handleCloseModal}>
          <div className="modal-content" onClick={(e) => e.stopPropagation()}>
            <h2>{editingExam ? "Chỉnh sửa đề thi" : "Thêm đề thi"}</h2>
            <form onSubmit={handleSubmit}>
              <div className="form-group">
                <label>Tiêu đề *</label>
                <input
                  type="text"
                  name="title"
                  value={formData.title}
                  onChange={handleInputChange}
                  required
                />
              </div>

              <div className="form-group">
                <label>Mô tả *</label>
                <textarea
                  name="description"
                  value={formData.description}
                  onChange={handleInputChange}
                  rows="4"
                  required
                />
              </div>

              <div className="form-group">
                <label>Tổng thời gian (phút) *</label>
                <input
                  type="number"
                  name="totalDuration"
                  value={formData.totalDuration}
                  onChange={handleInputChange}
                  min="0"
                  required
                />
              </div>

              <div className="form-group">
                <label>Ảnh đề thi</label>
                <input
                  type="file"
                  accept="image/*"
                  onChange={handleImageChange}
                />
                {imagePreview && (
                  <div style={{marginTop: '10px'}}>
                    <img 
                      src={imagePreview} 
                      alt="Preview" 
                      style={{maxWidth: '200px', maxHeight: '200px', objectFit: 'contain', borderRadius: '8px'}} 
                    />
                  </div>
                )}
              </div>

              <div className="form-actions">
                <button type="button" className="btn-secondary" onClick={handleCloseModal}>
                  Hủy
                </button>
                <button type="submit" className="btn-primary">
                  {editingExam ? "Cập nhật" : "Tạo mới"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default ExamsManagement;
