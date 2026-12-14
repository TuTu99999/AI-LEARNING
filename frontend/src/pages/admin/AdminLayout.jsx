import { Link, Navigate, Outlet, useLocation } from "react-router-dom";
import { ArrowLeft, BookOpen, Book, Clipboard, FileText, Grid, Headphones, HelpCircle, Layers, MessageCircle, Shield, Users, Zap } from "react-feather";
import { useAuth } from "../../context/AuthContext";
import { hasAdminAccess } from "../../utils/adminUsers";
import "../../assets/scss/_admin.scss";
import "./AdminShell.css";

const AdminLayout = () => {
  const location = useLocation();
  const { user } = useAuth();
  if (!hasAdminAccess(user)) return <Navigate to="/dashboard" replace />;

  const menuItems = [
    { path: "/admin/dashboard", label: "Tổng quan", icon: Grid },
    { path: "/admin/users", label: "Người dùng", icon: Users },
    { path: "/admin/exams", label: "Đề thi", icon: Book },
    { path: "/admin/examparts", label: "Phần thi", icon: Layers },
    { path: "/admin/questions", label: "Câu hỏi", icon: HelpCircle },
    { path: "/admin/userexams", label: "Bài làm", icon: Clipboard },
    { path: "/admin/vocabulary", label: "Kho từ vựng chung", icon: FileText },
    { path: "/admin/resources/dictation", label: "Nghe chép chính tả", icon: Headphones },
    { path: "/admin/resources/stories", label: "Truyện song ngữ", icon: BookOpen },
    { path: "/admin/resources/conversation", label: "Tình huống giao tiếp", icon: MessageCircle },
    { path: "/admin/rag-examples", label: "Dữ liệu AI", icon: Zap },
  ];

  return (
    <div className="admin-layout eng-admin-shell">
      <aside className="admin-sidebar">
        <div className="admin-sidebar-header">
          <Link to="/admin/dashboard" className="admin-brand"><span><BookOpen size={21} /></span>EasyEnglish<span className="admin-brand-dot">.</span></Link>
          <p>KHÔNG GIAN QUẢN TRỊ</p>
        </div>
        <nav className="admin-nav">
          <ul>
            {menuItems.map((item) => (
              <li
                key={item.path}
                className={location.pathname === item.path ? "active" : ""}
              >
                <Link to={item.path}>
                  <span className="icon"><item.icon size={18} /></span>
                  <span className="label">{item.label}</span>
                </Link>
              </li>
            ))}
          </ul>
        </nav>
        <div className="admin-sidebar-footer">
          <div className="admin-session"><Shield size={17} /><div><strong>{user.fullName || user.username}</strong><span>Quản trị viên</span></div></div>
          <Link to="/" className="back-to-home">
            <ArrowLeft size={15} />Về trang học tập
          </Link>
        </div>
      </aside>
      <main className="admin-content">
        <Outlet />
      </main>
    </div>
  );
};

export default AdminLayout;
