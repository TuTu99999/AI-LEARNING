import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Alert, Button, Spinner } from "react-bootstrap";
import { ArrowRight, ArrowUpRight, Book, BookOpen, CheckCircle, Clipboard, Clock, FileText, Headphones, HelpCircle, Layers, Lock, MessageCircle, RefreshCw, Shield, Unlock, Users, Zap } from "react-feather";
import { getAdminOverview } from "../../services/adminUserService";
import "./AdminDashboard.css";

const number = (value) => value?.toLocaleString("vi-VN") ?? "—";
const modules = [
  { to: "/admin/resources/dictation", title: "Nghe chép chính tả", text: "Bài nghe, từng câu, bản dịch và audio.", icon: Headphones, tone: "blue" },
  { to: "/admin/resources/stories", title: "Truyện song ngữ", text: "Nội dung tiếng Anh và bản dịch tiếng Việt.", icon: BookOpen, tone: "teal" },
  { to: "/admin/resources/conversation", title: "Tình huống giao tiếp", text: "Vai trò bot, câu mở đầu và nhiệm vụ.", icon: MessageCircle, tone: "purple" },
  { to: "/admin/exams", title: "Đề thi IELTS", text: "Quản lý bộ đề và nội dung luyện thi.", icon: Book, tone: "blue" },
  { to: "/admin/examparts", title: "Phần thi", text: "Sắp xếp các phần theo từng kỹ năng.", icon: Layers, tone: "teal" },
  { to: "/admin/questions", title: "Ngân hàng câu hỏi", text: "Câu hỏi, đáp án và phần giải thích.", icon: HelpCircle, tone: "amber" },
  { to: "/admin/userexams", title: "Bài làm của học viên", text: "Xem lịch sử và kết quả luyện thi.", icon: Clipboard, tone: "purple" },
  { to: "/admin/vocabulary", title: "Kho từ vựng chung", text: "Biên soạn nội dung chủ đề cho học viên.", icon: FileText, tone: "teal" },
  { to: "/admin/rag-examples", title: "Dữ liệu tham chiếu AI", text: "Xem và quản lý dữ liệu bài mẫu.", icon: Zap, tone: "blue" },
];

export default function AdminDashboard() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const abort = new AbortController(); setLoading(true); setError("");
    getAdminOverview(abort.signal).then((value) => { if (!abort.signal.aborted) setData(value); })
      .catch((failure) => { if (!abort.signal.aborted) setError(failure.response?.data?.message || "Chưa tải được tổng quan. Vui lòng thử lại."); })
      .finally(() => { if (!abort.signal.aborted) setLoading(false); });
    return () => abort.abort();
  }, [revision]);
  const date = data?.asOf ? new Date(data.asOf).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" }) : null;
  const stats = [
    { key: "totalUsers", title: "Người dùng", icon: Users, tone: "blue", to: "/admin/users" },
    { key: "totalExams", title: "Đề thi", icon: BookOpen, tone: "teal", to: "/admin/exams" },
    { key: "totalQuestions", title: "Câu hỏi", icon: HelpCircle, tone: "amber", to: "/admin/questions" },
    { key: "totalAttempts", title: "Lượt làm bài", icon: Clipboard, tone: "purple", to: "/admin/userexams" },
  ];
  return <div className="ad-page">
    <div className="ad-header"><div><span className="ad-eyebrow">EASYENGLISH · QUẢN TRỊ</span><h1>Tổng quan hệ thống</h1><p>Theo dõi học viên, nội dung và hoạt động quản trị.</p></div><Button variant="outline-primary" disabled={loading} onClick={() => setRevision((v) => v + 1)}>{loading ? <Spinner animation="border" size="sm" /> : <RefreshCw size={16} />}Làm mới</Button></div>
    {error && <Alert variant="danger">{error}<Button variant="link" onClick={() => setRevision((v) => v + 1)}>Thử lại</Button></Alert>}
    <div className="ad-stat-grid">{stats.map(({ key, title, icon: Icon, tone, to }) => <Link to={to} className="ad-stat" key={key}><div className="ad-stat-top"><span className={`ad-icon ${tone}`}><Icon size={20} /></span><ArrowUpRight size={16} /></div><strong data-stat={key}>{number(data?.[key])}</strong><span>{title}</span></Link>)}</div>
    <div className="ad-body"><div className="ad-main-column"><section className="ad-section"><div className="ad-section-heading"><h2>Không gian quản lý</h2><span>NỘI DUNG & HỌC TẬP</span></div><div className="ad-module-grid">{modules.map(({ to, title, text, icon: Icon, tone }) => <Link key={to} to={to} className="ad-module"><span className={`ad-icon ${tone}`}><Icon size={20} /></span><div><h3>{title}</h3><p>{text}</p></div><ArrowRight size={16} /></Link>)}</div></section>
      <section className="ad-activity"><div className="ad-section-heading"><h2><Clock size={17} />Hoạt động quản trị gần đây</h2><Link to="/admin/users">Người dùng <ArrowUpRight size={13} /></Link></div>{!data ? <div className="ad-activity-empty">{loading ? "Đang tải hoạt động…" : "Chưa tải được hoạt động."}</div> : !data.recentActions.length ? <div className="ad-activity-empty"><Clock size={24} /><p>Chưa có thao tác khóa hoặc mở khóa tài khoản.</p></div> : <ol>{data.recentActions.map((item, index) => <li key={index}><span className={`ad-activity-icon ${item.action === "LOCK" ? "locked" : "unlocked"}`}>{item.action === "LOCK" ? <Lock size={15} /> : <Unlock size={15} />}</span><div><strong>{item.action === "LOCK" ? "Khóa tài khoản" : "Mở khóa tài khoản"} <Link to={`/admin/users?search=${encodeURIComponent(item.username)}`}>@{item.username}</Link></strong><p>{item.reason}</p><small>{item.actor}</small></div><time>{new Date(item.time).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" })}</time></li>)}</ol>}</section>
    </div><aside className="ad-sidebar"><section className="ad-account-panel"><span className="ad-icon blue"><Shield size={22} /></span><h2>Quản lý tài khoản</h2><p>Xem hồ sơ, kiểm tra trạng thái và kiểm soát quyền truy cập.</p><div className="ad-account-counts"><div><span><CheckCircle size={14} />Hoạt động</span><strong data-stat="activeUsers">{number(data?.activeUsers)}</strong></div><div><span><Lock size={14} />Đã khóa</span><strong data-stat="lockedUsers">{number(data?.lockedUsers)}</strong></div><div><span><Clock size={14} />Chờ xác minh</span><strong data-stat="unverifiedUsers">{number(data?.unverifiedUsers)}</strong></div></div><Button as={Link} to="/admin/users">Quản lý người dùng <ArrowRight size={15} /></Button></section><div className="ad-data-note"><span><RefreshCw size={13} />{date ? `Cập nhật ${date}` : loading ? "Đang cập nhật…" : "Chưa có dữ liệu"}</span><p>Số liệu được tổng hợp từ dữ liệu hiện có của hệ thống.</p></div></aside></div>
  </div>;
}
