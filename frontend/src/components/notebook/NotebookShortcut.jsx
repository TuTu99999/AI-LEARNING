import { useEffect } from "react";
import { Link, useLocation } from "react-router-dom";
import { BookOpen, Edit3 } from "react-feather";
import { useAuth } from "../../context/AuthContext";
import { syncNotebook } from "../../services/notebookService.js";
import "../../styles/notebook.css";

export default function NotebookShortcut() {
  const { user } = useAuth();
  const { pathname } = useLocation();
  const owner = user?.username;
  useEffect(() => {
    if (!owner) return;
    const sync = () => syncNotebook(owner).catch(() => {});
    sync();
    const timer = window.setInterval(sync, 60000);
    window.addEventListener("online", sync);
    return () => { window.clearInterval(timer); window.removeEventListener("online", sync); };
  }, [owner]);
  if (!owner || pathname.startsWith("/admin") || pathname.startsWith("/ieltstest/attempt") || pathname === "/notebook") return null;
  const learningPage = pathname === "/review" || pathname === "/account" || pathname === "/dictation" || pathname.startsWith("/stories");
  return <Link to="/notebook" className={`notebook-shortcut${learningPage ? " learning-shortcut" : ""}`} aria-label="Mở sổ tay" title="Sổ tay">
    <BookOpen size={25} aria-hidden="true" /><Edit3 className="notebook-shortcut-pencil" size={14} aria-hidden="true" />
  </Link>;
}
