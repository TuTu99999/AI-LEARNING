const contractions = {"i'm":"i am","it's":"it is","that's":"that is","we're":"we are","you're":"you are","they're":"they are","don't":"do not","doesn't":"does not","didn't":"did not","can't":"cannot","won't":"will not","isn't":"is not","aren't":"are not","i'll":"i will","we'll":"we will","you'll":"you will","i've":"i have","we've":"we have"};
export const words = (text) => (String(text || "").normalize("NFKC").toLowerCase().replace(/[‘’]/g, "'").match(/[a-z0-9]+(?:'[a-z]+)?/g) || []).flatMap((word) => (contractions[word] || word).split(" "));
export function grade(expected, actual) {
  const a = words(expected), b = words(actual);
  const d = Array.from({length:a.length+1}, () => Array(b.length+1).fill(0));
  for(let i=0;i<=a.length;i++) d[i][b.length]=a.length-i;
  for(let j=0;j<=b.length;j++) d[a.length][j]=b.length-j;
  for(let i=a.length-1;i>=0;i--) for(let j=b.length-1;j>=0;j--) d[i][j]=Math.min(d[i+1][j]+1,d[i][j+1]+1,d[i+1][j+1]+(a[i]===b[j]?0:1));
  let i=0,j=0,correct=0; const tokens=[];
  while(i<a.length || j<b.length) {
    if(i<a.length && j<b.length && d[i][j]===d[i+1][j+1]+(a[i]===b[j]?0:1)) {
      const same=a[i]===b[j]; if(same) correct++;
      tokens.push({expected:a[i++],actual:b[j++],kind:same?"CORRECT":"WRONG"});
    } else if(i<a.length && d[i][j]===d[i+1][j]+1) tokens.push({expected:a[i++],actual:"",kind:"MISSING"});
    else tokens.push({expected:"",actual:b[j++],kind:"EXTRA"});
  }
  return {accuracy:a.length || b.length?Math.round(100*correct/Math.max(a.length,b.length)):100, correct, expectedCount:a.length, tokens};
}
export const maskedWords = (result) => result.tokens.map(({actual,kind}) => ({label:kind==="MISSING"?"____":actual,kind}));
export const completed = (attempt) => attempt.state.checked.every(Boolean);
export const accuracy = (lesson, state, first=false) => Math.round(lesson.sentences.reduce((sum,sentence,i)=>sum+(!first && !state.checked[i]?0:grade(sentence.text,first?state.firstAnswers[i]:state.answers[i]).accuracy),0)/lesson.sentences.length);
export function newAttempt(lesson, id) {
  const n=lesson.sentences.length;
  return {id,state:{lessonId:lesson.id,answers:Array(n).fill(""),checked:Array(n).fill(false),firstAnswers:Array(n).fill(null),assisted:Array(n).fill(false),index:0,revision:1},updatedAt:new Date().toISOString(),syncedRevision:0};
}
export function change(attempt, patch) {
  return {...attempt,state:{...attempt.state,...patch,revision:attempt.state.revision+1},updatedAt:new Date().toISOString()};
}
export function checkAnswer(attempt, lesson) {
  const s=attempt.state,i=s.index;
  if(!words(s.answers[i]).length) return attempt;
  const checked=[...s.checked],firstAnswers=[...s.firstAnswers];
  checked[i]=grade(lesson.sentences[i].text,s.answers[i]).accuracy===100;
  if(firstAnswers[i]===null) firstAnswers[i]=s.answers[i];
  return change(attempt,{checked,firstAnswers});
}
export function retrySentence(attempt,index=attempt.state.index) {
  const answers=[...attempt.state.answers],checked=[...attempt.state.checked];
  answers[index]="";checked[index]=false;
  return change(attempt,{answers,checked,index});
}
export function revealAnswer(attempt,lesson) {
  const s=attempt.state,i=s.index,answers=[...s.answers],checked=[...s.checked],firstAnswers=[...s.firstAnswers],assisted=[...s.assisted];
  answers[i]=lesson.sentences[i].text;checked[i]=true;assisted[i]=true;
  if(firstAnswers[i]===null) firstAnswers[i]="";
  return change(attempt,{answers,checked,firstAnswers,assisted});
}
export function mergeRemote(local, remote) {
  if(!local || local.state.revision<=local.syncedRevision) return {...remote,syncedRevision:remote.state.revision,conflict:false};
  if(JSON.stringify(local.state)===JSON.stringify(remote.state)) return {...local,syncedRevision:remote.state.revision,conflict:false};
  return remote.state.revision>=local.state.revision?{...local,conflict:true}:local;
}
