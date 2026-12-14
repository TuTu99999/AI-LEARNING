import { ArrowUpRight, BarChart2, BookOpen, Headphones, Mic, PenTool } from "react-feather";
import { Link } from "react-router-dom";
import { bandText } from "../../utils/dashboardModel";

const icons = { LISTENING: Headphones, READING: BookOpen, WRITING: PenTool, SPEAKING: Mic };

export default function ProgressOverview({ stats, error, onRetry }) {
  const complete = stats.overall !== null;
  const progress = complete ? stats.overall / 9 : stats.assessed / 4;
  return <section className="dash-panel dash-overview" aria-labelledby="dash-overview-title">
    <div className="dash-panel-heading"><div><span className="dash-eyebrow">TỪNG BƯỚC TIẾN BỘ</span><h2 id="dash-overview-title">Bức tranh học tập của bạn</h2></div><span className="dash-heading-icon"><BarChart2 size={20} /></span></div>
    {error ? <div className="dash-section-error" role="alert"><p>Chưa tải được kết quả học tập.</p><button onClick={onRetry}>Thử lại</button></div> : <>
      <div className="dash-overview-body">
        <div className="dash-score-circle">
          <svg viewBox="0 0 200 200" aria-hidden="true"><circle cx="100" cy="100" r="83" className="dash-ring-track" /><circle cx="100" cy="100" r="83" className="dash-ring-value" pathLength="100" strokeDasharray={`${Math.min(progress, 1) * 100} 100`} /></svg>
          <div><strong data-testid="dashboard-overall">{complete ? bandText(stats.overall) : `${stats.assessed}/4`}</strong><span>{complete ? "Band trung bình" : "Kỹ năng có kết quả"}</span></div>
        </div>
        <div className="dash-skill-scores">{stats.skills.map(skill => {
          const Icon = icons[skill.key];
          return <Link className={`dash-skill-score dash-tone-${skill.tone}`} key={skill.key} to={`/ieltstest/${skill.slug}`}>
            <span className="dash-skill-icon"><Icon size={18} /></span><div><div className="dash-skill-score-label"><strong>{skill.title}</strong><span>{skill.count ? bandText(skill.score) : "Chưa có bài"}</span></div>
              <div className="dash-skill-track" aria-hidden="true"><span style={{ width: `${(skill.score ?? 0) / 9 * 100}%` }} /></div></div><ArrowUpRight size={14} />
          </Link>;
        })}</div>
      </div>
      <div className="dash-overview-footer"><span>{complete ? "Trung bình kết quả các bài đã nộp của 4 kỹ năng." : "Hoàn thành đủ 4 kỹ năng để xem Band trung bình."}</span><span><strong>{stats.completedParts}</strong> bài kỹ năng đã hoàn thành</span></div>
    </>}
  </section>;
}
