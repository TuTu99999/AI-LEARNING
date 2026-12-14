import { ArrowRight, BookOpen, CheckCircle, FileText } from "react-feather";
import { Link } from "react-router-dom";
import { bandText, resultLink } from "../../utils/dashboardModel";

export default function RecentResults({ tests, error, onRetry }) {
  return <section className="dash-panel dash-recent" aria-labelledby="dash-recent-title">
    <div className="dash-panel-heading"><div><span className="dash-eyebrow">NHÌN LẠI ĐỂ TIẾN XA</span><h2 id="dash-recent-title">Bài làm gần đây</h2></div><Link to="/history" className="dash-text-button">Tất cả <ArrowRight size={14} /></Link></div>
    {error ? <div className="dash-section-error" role="alert">Chưa tải được lịch sử bài làm.<button onClick={onRetry}>Thử lại</button></div>
      : !tests.length ? <div className="dash-results-empty"><span><FileText size={30} /></span><h3>Bài luyện đầu tiên đang chờ bạn</h3><p>Chọn một kỹ năng để bắt đầu. Kết quả của bạn sẽ xuất hiện ở đây.</p><Link to="/dashboard/tests">Khám phá đề thi <ArrowRight size={14} /></Link></div>
        : <div className="dash-result-list">{tests.slice(0, 5).map(test => <Link className="dash-result" key={`${test.userExamId}-${test.userExamPartId || "full"}`} to={resultLink(test)}>
          <span className="dash-result-icon"><BookOpen size={19} /></span><div className="dash-result-main"><span className="dash-result-type">{test.isFullTest ? "Đủ 4 kỹ năng" : test.skillType}</span><h3>{test.examName}</h3><span className="dash-result-date">{test.testDate ? new Date(test.testDate).toLocaleDateString("vi-VN") : ""}<CheckCircle size={12} />Đã hoàn thành</span></div><div className="dash-result-band"><strong>{bandText(test.score)}</strong><small>{test.isFullTest ? "Điểm TB" : "Band"}</small></div><ArrowRight className="dash-result-arrow" size={17} />
        </Link>)}</div>}
  </section>;
}
