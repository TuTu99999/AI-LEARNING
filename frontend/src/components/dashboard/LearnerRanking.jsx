import { useState } from "react";
import { Alert, Button, Modal, Spinner } from "react-bootstrap";
import { Award } from "react-feather";
import { createBackendClient } from "../../utils/http";
import { bandText } from "../../utils/dashboardModel";
import ListPagination from "../layout/ListPagination";

const client = createBackendClient();
function RankingRows({ rows }) {
  return <ol className="dash-ranking-list">{rows.map(row => <li key={row.userId || row.rank} className={row.currentUser ? "is-you" : ""}><span className={`dash-rank rank-${row.rank}`}>{row.rank}</span><div><strong>{row.fullName || row.userName || "Học viên"}{row.currentUser && <small>Bạn</small>}</strong><span>{row.totalTests || 0} bài thi</span></div><b>{bandText(row.score)}</b></li>)}</ol>;
}
export default function LearnerRanking({ rows, error, onRetry }) {
  const [show, setShow] = useState(false), [busy, setBusy] = useState(false);
  const [full, setFull] = useState([]), [failure, setFailure] = useState("");
  const [page, setPage] = useState(1);
  async function open() {
    setShow(true); setBusy(true); setFailure(""); setPage(1);
    try { const { data } = await client.get("/userexams/leaderboard", { params: { limit: 50 } }); if (data.code !== 200) throw new Error(); setFull(data.result || []); }
    catch { setFailure("Chưa tải được bảng xếp hạng. Hãy thử lại."); }
    finally { setBusy(false); }
  }
  return <>
    <section className="dash-panel dash-ranking"><div className="dash-panel-heading"><h2><Award size={19} /> Cùng nhau tiến bộ</h2><span className="dash-top-label">TOP 5</span></div>
      {error ? <div className="dash-section-error" role="alert">Chưa tải được bảng xếp hạng.<button onClick={onRetry}>Thử lại</button></div> : rows.length ? <RankingRows rows={rows} /> : <p className="dash-ranking-empty">Chưa có kết quả xếp hạng.</p>}
      <button className="dash-ranking-more" onClick={open}>Xem bảng xếp hạng</button>
    </section>
    <Modal show={show} onHide={() => setShow(false)} centered className="learning-modal"><Modal.Header closeButton><Modal.Title>Top 50 học viên</Modal.Title></Modal.Header><Modal.Body>{busy ? <div className="learning-loading"><Spinner animation="border" size="sm" />Đang tải…</div> : failure ? <Alert variant="danger">{failure}<Button onClick={open}>Thử lại</Button></Alert> : <><RankingRows rows={full.slice((page - 1) * 12, page * 12)} />{!full.length && <p>Chưa có kết quả xếp hạng.</p>}<ListPagination total={full.length} page={page} size={12} onPage={setPage} /></>}</Modal.Body></Modal>
  </>;
}
