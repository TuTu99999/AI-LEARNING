import { Link } from "react-router-dom";
import { ChevronRight, Grid } from "react-feather";
import "../../styles/learning-workspace.css";

export default function LearningHeader({ title, subtitle, label, icon: Icon, children }) {
  return <header className="learning-header">
    <div className="learning-breadcrumb"><Link to="/dashboard"><Grid size={13} /> Góc học tập</Link><ChevronRight size={13} /><span>{label || title}</span></div>
    <div className="learning-header-main"><div className="learning-title-group"><span className="learning-title-icon"><Icon size={26} strokeWidth={1.8} /></span><div><h1>{title}</h1><p>{subtitle}</p></div></div><div className="learning-header-actions">{children}</div></div>
  </header>;
}
