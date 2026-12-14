export const DASHBOARD_SKILLS = [
  { key: "LISTENING", title: "Listening", label: "Nghe", slug: "listening", tone: "blue", description: "Nghe hiểu và luyện đề" },
  { key: "READING", title: "Reading", label: "Đọc", slug: "reading", tone: "teal", description: "Đọc hiểu và tìm thông tin" },
  { key: "WRITING", title: "Writing", label: "Viết", slug: "writing", tone: "orange", description: "Viết bài và nhận xét từ AI" },
  { key: "SPEAKING", title: "Speaking", label: "Nói", slug: "speaking", tone: "violet", description: "Luyện nói và đánh giá với AI" },
];

export const validBand = value => typeof value === "number" && Number.isFinite(value) && value >= 0 && value <= 9;
export const bandText = value => validBand(value) ? value.toFixed(1) : "—";
export const roundBand = value => Math.round(value * 2) / 2;

export function dashboardStats(exams = []) {
  const collected = Object.fromEntries(DASHBOARD_SKILLS.map(skill => [skill.key, []]));
  let completedTests = 0;
  for (const exam of exams) {
    let hasResult = false;
    for (const part of exam.parts || []) {
      if (part.submitted && validBand(part.score) && collected[part.skillType]) {
        collected[part.skillType].push(part.score);
        hasResult = true;
      }
    }
    if (hasResult) completedTests++;
  }
  const skills = DASHBOARD_SKILLS.map(skill => {
    const scores = collected[skill.key];
    const average = scores.length ? scores.reduce((sum, value) => sum + value, 0) / scores.length : null;
    return { ...skill, count: scores.length, average, score: average === null ? null : roundBand(average) };
  });
  const assessed = skills.filter(skill => skill.count > 0).length;
  const overall = assessed === 4 ? roundBand(skills.reduce((sum, skill) => sum + skill.average, 0) / 4) : null;
  return { skills, overall, assessed, completedTests, completedParts: skills.reduce((sum, skill) => sum + skill.count, 0) };
}

export function upcomingEvents(events = [], now = new Date()) {
  return events.filter(event => !event.completed && new Date(event.scheduledTime).getTime() >= now.getTime())
    .sort((a, b) => new Date(a.scheduledTime) - new Date(b.scheduledTime));
}

export function localDateKey(value) {
  const date = new Date(value);
  if (!Number.isFinite(date.getTime())) return "";
  return `${date.getFullYear()}-${date.getMonth() + 1}-${date.getDate()}`;
}

export function resultLink(test) {
  if (test.isFullTest && test.userExamId) return `/ieltstest/fulltest/result/${test.userExamId}`;
  const skill = DASHBOARD_SKILLS.find(item => item.key === test.skillType);
  return skill && test.userExamPartId ? `/ieltstest/${skill.slug}/result/${test.userExamPartId}` : "/history";
}
