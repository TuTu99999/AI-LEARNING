import { useEffect } from "react";
import { Button } from "react-bootstrap";
import { ArrowRight, BookOpen, Calendar, ChevronRight, Edit3, Grid, Headphones, Layers, RefreshCw } from "react-feather";
import { Link } from "react-router-dom";
import { useAuth } from "../../context/AuthContext";
import useDashboardData from "../../hooks/useDashboardData";
import { dashboardStats, upcomingEvents } from "../../utils/dashboardModel";
import ProgressOverview from "../../components/dashboard/ProgressOverview";
import TargetCard from "../../components/dashboard/TargetCard";
import StudySchedule from "../../components/dashboard/StudySchedule";
import PracticeSkills from "../../components/dashboard/PracticeSkills";
import RecentResults from "../../components/dashboard/RecentResults";
import LearnerRanking from "../../components/dashboard/LearnerRanking";
import "../../styles/learning-workspace.css";
import "./DashboardPage.css";

const resources = [
  { to: "/dictation", icon: Headphones, title: "Nghe chép chính tả", text: "Nghe từng câu, kiểm tra từng từ.", tone: "blue" },
  { to: "/review", icon: Layers, title: "Ôn từ ngắt quãng", text: "Nhớ lâu hơn, từng từ một.", tone: "blue" },
  { to: "/stories", icon: BookOpen, title: "Đọc song ngữ", text: "Đọc truyện và lưu từ mới.", tone: "teal" },
  { to: "/notebook", icon: Edit3, title: "Sổ tay của bạn", text: "Giữ lại những điều vừa học.", tone: "violet" },
];

export default function DashboardPage() {
  const { user } = useAuth();
  const { values, errors, loading, reload } = useDashboardData(user?.username);
  const stats = dashboardStats(values.exams || []);
  const nextEvent = upcomingEvents(values.events || [])[0];
  const name = values.profile?.name || user?.fullName || user?.username;
  const firstName = name?.trim().split(/\s+/).at(-1);
  const initialLoading = loading && !Object.keys(values).length;
  useEffect(() => { document.title = "Tổng quan học tập | EasyEnglish"; }, []);
  return <main className="learning-page learner-dashboard">
    <header className="dash-welcome"><div><span className="dash-eyebrow">KHÔNG GIAN HỌC TẬP</span><h1>{firstName ? `Chào ${firstName}, cùng luyện tập nhé!` : "Cùng tiến gần hơn đến mục tiêu IELTS"}</h1><p>Mỗi bài luyện là một bước tiến mới của bạn.</p></div>
      <div className="dash-welcome-actions"><span className="dash-today"><Calendar size={15} />{new Date().toLocaleDateString("vi-VN", { day: "numeric", month: "long" })}</span><Button as={Link} to="/dashboard/tests"><Grid size={16} />Khám phá đề thi<ArrowRight size={16} /></Button></div>
    </header>
    {initialLoading ? <div className="dash-skeleton" role="status" aria-label="Đang tải tổng quan"><div /><div /><div /><div /><span className="visually-hidden">Đang tải tổng quan…</span></div> : <>
      <div className="dash-top-grid"><ProgressOverview stats={stats} error={errors.exams} onRetry={reload} /><aside className="dash-aside"><TargetCard bandScore={values.profile?.bandsTarget} nextEvent={nextEvent} error={errors.profile} scheduleError={errors.events} /><StudySchedule events={values.events || []} error={errors.events} onRefresh={reload} refreshing={loading} /></aside></div>
      <section className="dash-section" aria-labelledby="dash-practice-title"><div className="dash-section-heading"><div><span className="dash-eyebrow">CHỌN MỘT KỸ NĂNG</span><h2 id="dash-practice-title">Hôm nay bạn muốn luyện gì?</h2></div><Link to="/dashboard/tests">Kho đề thi<ArrowRight size={15} /></Link></div><PracticeSkills /></section>
      <div className="dash-bottom-grid"><RecentResults tests={values.history || []} error={errors.history} onRetry={reload} /><LearnerRanking rows={values.leaderboard || []} error={errors.leaderboard} onRetry={reload} /></div>
      <section className="dash-section dash-resources" aria-labelledby="dash-resources-title"><div className="dash-section-heading"><div><span className="dash-eyebrow">THÊM MỘT CHÚT MỖI NGÀY</span><h2 id="dash-resources-title">Nuôi dưỡng thói quen học tập</h2></div></div><div className="dash-resource-grid">{resources.map(({ to, icon: Icon, title, text, tone }) => <Link key={to} to={to} className={`dash-resource dash-tone-${tone}`}><span className="dash-skill-icon"><Icon size={20} /></span><div><h3>{title}</h3><p>{text}</p></div><ChevronRight size={16} /></Link>)}</div></section>
      <div className="dash-page-footer"><span>Dữ liệu từ các bài làm và lịch ôn của bạn.</span><button disabled={loading} onClick={reload}><RefreshCw size={13} className={loading ? "dash-spinning" : ""} />{loading ? "Đang cập nhật…" : "Cập nhật dữ liệu"}</button></div>
    </>}
  </main>;
}
