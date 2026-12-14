import { useState } from "react";
import { Alert, Button, Modal } from "react-bootstrap";
import { Calendar, Check, ChevronLeft, ChevronRight, Clock, Plus, Trash2 } from "react-feather";
import { Link } from "react-router-dom";
import { deleteScheduleEvent, markAsCompleted } from "../../services/scheduleService";
import { localDateKey, upcomingEvents } from "../../utils/dashboardModel";

const dateLabel = value => new Date(value).toLocaleString("vi-VN", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });

export default function StudySchedule({ events, error, onRefresh, refreshing }) {
  const [show, setShow] = useState(false);
  const [selected, setSelected] = useState(new Date());
  const [month, setMonth] = useState(() => new Date(new Date().getFullYear(), new Date().getMonth(), 1));
  const [busy, setBusy] = useState(false), [failure, setFailure] = useState("");
  const [removing, setRemoving] = useState(null);
  const today = new Date();
  const week = Array.from({ length: 7 }, (_, index) => new Date(today.getFullYear(), today.getMonth(), today.getDate() + index));
  const next = upcomingEvents(events)[0];
  const matching = date => events.filter(event => localDateKey(event.scheduledTime) === localDateKey(date));
  const days = Array.from({ length: new Date(month.getFullYear(), month.getMonth() + 1, 0).getDate() }, (_, index) => new Date(month.getFullYear(), month.getMonth(), index + 1));
  const blanks = Array.from({ length: (month.getDay() + 6) % 7 });
  async function act(event, remove = false) {
    setBusy(true); setFailure("");
    try { await (remove ? deleteScheduleEvent(event.id) : markAsCompleted(event.id)); setRemoving(null); onRefresh(); }
    catch (issue) { setFailure(issue.response?.data?.message || "Chưa cập nhật được lịch. Hãy thử lại."); }
    finally { setBusy(false); }
  }
  function openDate(date) { setSelected(date); setMonth(new Date(date.getFullYear(), date.getMonth(), 1)); setShow(true); }
  return <>
    <section className="dash-panel dash-schedule" aria-labelledby="dash-schedule-title">
      <div className="dash-panel-heading"><h2 id="dash-schedule-title"><Calendar size={17} /> Lịch ôn thi</h2><button className="dash-text-button" onClick={() => setShow(true)}>Xem lịch</button></div>
      {error ? <div className="dash-section-error" role="alert">Chưa tải được lịch ôn.<button onClick={onRefresh}>Thử lại</button></div> : <>
        <div className="dash-week">{week.map((date, index) => <button key={localDateKey(date)} className={index === 0 ? "today" : ""} aria-label={`Xem lịch ngày ${date.toLocaleDateString("vi-VN")}`} onClick={() => openDate(date)}>
          <span>{date.toLocaleDateString("vi-VN", { weekday: "short" })}</span><strong>{date.getDate()}</strong><i className={matching(date).length ? "has-event" : ""} /></button>)}</div>
        {next ? <button className="dash-next-event" onClick={() => openDate(new Date(next.scheduledTime))}><span className="dash-event-dot" /><div><strong>{next.examTitle}</strong><span><Clock size={12} />{dateLabel(next.scheduledTime)} · {next.testType === "FULL_TEST" ? "Đủ 4 kỹ năng" : next.testType}</span></div><ChevronRight size={16} /></button>
          : <div className="dash-schedule-empty"><Calendar size={23} /><div><strong>Chưa có lịch sắp tới</strong><Link to="/dashboard/tests">Chọn đề và đặt lịch <Plus size={12} /></Link></div></div>}
      </>}
    </section>
    <Modal show={show} onHide={() => !busy && setShow(false)} centered size="lg" className="learning-modal dash-calendar-modal">
      <Modal.Header closeButton={!busy}><Modal.Title>Lịch ôn thi của bạn</Modal.Title></Modal.Header>
      <Modal.Body>{failure && <Alert variant="danger">{failure}</Alert>}{error && <Alert variant="warning">Chưa tải được lịch ôn. <button onClick={onRefresh}>Thử lại</button></Alert>}
        <div className="dash-calendar-layout"><div><div className="dash-month-heading"><button aria-label="Tháng trước" onClick={() => setMonth(new Date(month.getFullYear(), month.getMonth() - 1, 1))}><ChevronLeft size={18} /></button><strong>Tháng {month.getMonth() + 1}, {month.getFullYear()}</strong><button aria-label="Tháng sau" onClick={() => setMonth(new Date(month.getFullYear(), month.getMonth() + 1, 1))}><ChevronRight size={18} /></button></div>
          <div className="dash-month-grid">{["T2", "T3", "T4", "T5", "T6", "T7", "CN"].map(day => <small key={day}>{day}</small>)}{blanks.map((_, index) => <span key={`blank-${index}`} />)}
            {days.map(date => <button key={localDateKey(date)} aria-label={date.toLocaleDateString("vi-VN")} aria-pressed={localDateKey(date) === localDateKey(selected)} onClick={() => { setSelected(date); setRemoving(null); }}><span>{date.getDate()}</span>{matching(date).length > 0 && <i />}</button>)}
          </div></div>
          <div className="dash-calendar-events"><h3>{selected.toLocaleDateString("vi-VN", { weekday: "long", day: "numeric", month: "long" })}</h3>
            {!matching(selected).length && <p className="dash-calendar-empty">Ngày này chưa có lịch ôn.</p>}
            {matching(selected).map(event => <article key={event.id}><span className="dash-event-type">{event.testType === "FULL_TEST" ? "Đủ 4 kỹ năng" : event.testType}</span><h4>{event.examTitle}</h4><p><Clock size={13} /> {dateLabel(event.scheduledTime)}</p>
              {event.completed ? <span className="dash-event-complete"><Check size={14} /> Đã hoàn thành</span> : <div className="dash-event-actions"><Button size="sm" disabled={busy || refreshing} onClick={() => act(event)}><Check size={14} />Hoàn thành</Button><Button size="sm" variant="light" aria-label={`Xóa lịch ${event.examTitle}`} disabled={busy || refreshing} onClick={() => setRemoving(event.id)}><Trash2 size={15} /></Button></div>}
              {removing === event.id && <div className="dash-delete-confirm"><span>Xóa lịch ôn này?</span><button disabled={busy} onClick={() => act(event, true)}>Xóa lịch</button><button disabled={busy} onClick={() => setRemoving(null)}>Giữ lại</button></div>}
            </article>)}
          </div></div>
      </Modal.Body><Modal.Footer><Button as={Link} to="/dashboard/tests" variant="outline-primary"><Plus size={16} />Đặt lịch với một đề thi</Button><Button onClick={() => setShow(false)} disabled={busy}>Xong</Button></Modal.Footer>
    </Modal>
  </>;
}
