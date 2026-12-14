import { Dropdown } from "react-bootstrap";
import { Link } from "react-router-dom";
import { ArrowUpRight, BookOpen, ChevronDown, LogOut, Shield, User } from "react-feather";
import PropTypes from "prop-types";
import { hasAdminAccess } from "../../../utils/adminUsers";

export default function AccountMenu({ user, onNavigate, onLogout }) {
  const admin = hasAdminAccess(user);
  const name = user.fullName?.trim() || user.username || "Bạn học";
  const initials = name.split(/\s+/).slice(-2).map(word => word[0]).join("").toLocaleUpperCase("vi");
  const items = [
    { to: "/account", icon: User, title: "Hồ sơ cá nhân", subtitle: "Thông tin và bảo mật" },
    { to: "/notebook", icon: BookOpen, title: "Sổ tay của tôi", subtitle: "Ghi chú và từ đã lưu" },
    ...(admin ? [{ to: "/admin/dashboard", icon: Shield, title: "Quản trị hệ thống", subtitle: "Quản lý nội dung và học viên" }] : []),
  ];
  return <Dropdown className="eng-account-menu">
    <Dropdown.Toggle className="eng-account-toggle" aria-label="Tài khoản">
      <span className="eng-account-avatar" aria-hidden="true">{initials}</span><ChevronDown size={14} aria-hidden="true" />
    </Dropdown.Toggle>
    <Dropdown.Menu align="end" className="eng-account-panel">
      <div className="eng-account-heading"><span className="eng-account-avatar" aria-hidden="true">{initials}</span>
        <div><strong>{name}</strong><span>{admin ? "Quản trị viên" : "Học viên"}</span></div></div>
      <div className="eng-account-options">{items.map(({ to, icon: Icon, title, subtitle }) =>
        <Dropdown.Item as={Link} key={to} to={to} onClick={onNavigate}>
          <span className="eng-account-item-icon"><Icon size={18} /></span>
          <span className="eng-account-item-text"><strong>{title}</strong><small>{subtitle}</small></span>
          <ArrowUpRight className="eng-account-arrow" size={15} />
        </Dropdown.Item>)}</div>
      <div className="eng-account-footer"><Dropdown.Item className="eng-account-logout" onClick={onLogout}>
        <LogOut size={17} /><span>Đăng xuất</span></Dropdown.Item></div>
    </Dropdown.Menu>
  </Dropdown>;
}
AccountMenu.propTypes = { user: PropTypes.object.isRequired, onNavigate: PropTypes.func.isRequired, onLogout: PropTypes.func.isRequired };
