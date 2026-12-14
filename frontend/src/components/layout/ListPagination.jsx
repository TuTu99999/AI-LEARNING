import { ChevronLeft, ChevronRight } from "react-feather";
import PropTypes from "prop-types";
import { pageInfo, pageNumbers } from "../../utils/pagination";
import "../../styles/list-pagination.css";

export default function ListPagination({ total, page, size, onPage, onSize, busy = false }) {
  const info = pageInfo(total, page, size);
  return <div className="eng-list-pagination" aria-busy={busy}>
    <span className="eng-page-summary" aria-live="polite">{total ? `${info.start + 1}–${info.end} / ${total} mục` : "0 mục"}</span>
    {onSize && <label>Số mục mỗi trang<select aria-label="Số mục mỗi trang" value={size} disabled={busy}
      onChange={event => onSize(Number(event.target.value))}>{[12, 20, 50].map(value => <option key={value}>{value}</option>)}</select></label>}
    <nav aria-label="Phân trang" className="eng-page-buttons">
      <button aria-label="Trang trước" disabled={busy || info.page <= 1} onClick={() => onPage(info.page - 1)}><ChevronLeft size={17} /></button>
      {pageNumbers(info.page, info.pages).map(value => typeof value === "string" ? <span key={value}>…</span> :
        <button key={value} aria-label={`Trang ${value}`} aria-current={value === info.page ? "page" : undefined}
          disabled={busy} onClick={() => onPage(value)}>{value}</button>)}
      <button aria-label="Trang sau" disabled={busy || info.page >= info.pages} onClick={() => onPage(info.page + 1)}><ChevronRight size={17} /></button>
    </nav>
  </div>;
}
ListPagination.propTypes = { total: PropTypes.number.isRequired, page: PropTypes.number.isRequired, size: PropTypes.number.isRequired,
  onPage: PropTypes.func.isRequired, onSize: PropTypes.func, busy: PropTypes.bool };
