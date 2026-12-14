import { ArrowUpRight, BookOpen, Headphones, Mic, PenTool } from "react-feather";
import { Link } from "react-router-dom";
import { DASHBOARD_SKILLS } from "../../utils/dashboardModel";

const icons = { LISTENING: Headphones, READING: BookOpen, WRITING: PenTool, SPEAKING: Mic };

export default function PracticeSkills() {
  return <div className="dash-modules">{DASHBOARD_SKILLS.map(skill => {
    const Icon = icons[skill.key];
    return <Link key={skill.key} className={`dash-module dash-tone-${skill.tone}`} to={`/ieltstest/${skill.slug}`}>
      <div className="dash-module-top"><span className="dash-skill-icon"><Icon size={23} /></span><ArrowUpRight size={19} /></div>
      <h3>{skill.title}<span>{skill.label}</span></h3><p>{skill.description}</p><span className="dash-module-action">Luyện ngay <ArrowUpRight size={14} /></span>
    </Link>;
  })}</div>;
}
