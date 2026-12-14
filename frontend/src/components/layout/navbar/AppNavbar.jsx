import { useState } from "react";
import { Link, NavLink, useLocation } from "react-router-dom";
import { Dropdown, Navbar } from "react-bootstrap";
import { ArrowUpRight, BookOpen, ChevronDown, Grid, Headphones, Menu, Mic, PenTool, X } from "react-feather";
import { useAuth } from "../../../context/AuthContext";
import AccountMenu from "./AccountMenu";
import LoadingBar from "../LoadingBar/LoadingBar";
import "../../../styles/site-navigation.css";

const links = [["/dashboard", "Tổng quan"], ["/stories", "Đọc song ngữ"], ["/review", "Ôn từ"], ["/notebook", "Sổ tay"]];
const skills = [["listening", "Listening", Headphones], ["reading", "Reading", BookOpen], ["writing", "Writing", PenTool], ["speaking", "Speaking", Mic]];

export default function AppNavbar() {
  const { user, logoutUser } = useAuth();
  const { pathname } = useLocation();
  const [expanded, setExpanded] = useState(false);
  const close = () => setExpanded(false);
  return <div className="eng-site-nav">
    <Navbar expand="lg" expanded={expanded} onToggle={setExpanded} aria-label="Điều hướng chính">
      <div className="eng-nav-inner">
        <Navbar.Brand as={Link} to="/" onClick={close} className="eng-brand"><span><BookOpen size={21} /></span>EasyEnglish<span className="eng-brand-dot">.</span></Navbar.Brand>
        <Navbar.Toggle aria-controls="eng-navigation" label={expanded ? "Đóng menu" : "Mở menu"}>{expanded ? <X size={22} /> : <Menu size={22} />}</Navbar.Toggle>
        <Navbar.Collapse id="eng-navigation">
          <nav className="eng-nav-links">{links.map(([to, label]) => <NavLink key={to} to={to} onClick={close} className={({ isActive }) => isActive ? "eng-nav-link active" : "eng-nav-link"}>{label}</NavLink>)}</nav>
          <div className="eng-nav-actions">
            <Dropdown className="eng-exam-menu"><Dropdown.Toggle className={`eng-exam-toggle ${pathname.startsWith("/ieltstest") ? "active" : ""}`}><Grid size={16} /> Luyện IELTS <ChevronDown size={15} /></Dropdown.Toggle>
              <Dropdown.Menu align="end"><div className="eng-menu-caption">CHỌN KỸ NĂNG</div>{skills.map(([slug, label, Icon]) => <Dropdown.Item as={Link} key={slug} to={`/ieltstest/${slug}/`} onClick={close}><Icon size={18} /><span>{label}</span><ArrowUpRight size={15} /></Dropdown.Item>)}<Dropdown.Divider /><Dropdown.Item as={Link} to="/dictation" onClick={close}><Headphones size={18} /><span>Nghe chép chính tả</span><ArrowUpRight size={15} /></Dropdown.Item></Dropdown.Menu>
            </Dropdown>
            {user ? <AccountMenu user={user} onNavigate={close} onLogout={() => { close(); logoutUser(); }} />
              : <Link className="eng-login" to="/login/" onClick={close}>Đăng nhập <ArrowUpRight size={16} /></Link>}
          </div>
        </Navbar.Collapse>
      </div>
    </Navbar><LoadingBar />
  </div>;
}
