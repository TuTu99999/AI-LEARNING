import { ArrowUpRight, Flag } from "react-feather";
import { Link } from "react-router-dom";
import { bandText, validBand } from "../../utils/dashboardModel";

export default function TargetCard({ bandScore, nextEvent, error, scheduleError }) {
  const hasTarget = validBand(bandScore) && bandScore > 0;
  return <section className="dash-goal" aria-label="Mục tiêu IELTS">
    <div className="dash-goal-top"><span><Flag size={16} /> Mục tiêu IELTS</span><Link to="/account" aria-label="Chỉnh sửa mục tiêu"><ArrowUpRight size={18} /></Link></div>
    <div className="dash-goal-number"><strong>{error ? "—" : hasTarget ? bandText(bandScore) : "Chưa đặt"}</strong>{!error && hasTarget && <span>Band mục tiêu</span>}</div>
    <div className="dash-goal-date"><span>Lịch thi tiếp theo</span><strong>{scheduleError ? "Chưa tải được lịch" : nextEvent ? new Date(nextEvent.scheduledTime).toLocaleDateString("vi-VN") : "Chưa đặt lịch"}</strong></div>
    {!error && !hasTarget && <Link className="dash-goal-set" to="/account">Đặt mục tiêu của bạn <ArrowUpRight size={14} /></Link>}
    {error && <small>Chưa tải được thông tin mục tiêu.</small>}
  </section>;
}
