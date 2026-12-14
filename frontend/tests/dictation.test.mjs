import test from 'node:test';
test('ambiguous wrong partial answer aligns at the left, missing tail stays masked', () => {
  const result = grade('she walks to work in the morning today', "hi i'am");
  assert.deepEqual(result.tokens.slice(0,2).map(word=>word.actual), ['hi', "i'am"]);
  assert.ok(result.tokens.slice(2).every(word=>word.kind === 'MISSING'));
  assert.ok(maskedWords(result).slice(2).every(word=>word.label === '____'));
});
import assert from 'node:assert/strict';
import {grade,maskedWords,newAttempt,change,checkAnswer,retrySentence,revealAnswer,accuracy,completed,mergeRemote} from '../src/utils/dictation.js';
const lesson={id:'test',sentences:[{text:'I usually wake up at seven.',translation:'Tôi dậy lúc bảy giờ.'}]};
test('word alignment normalizes case, punctuation and contractions',()=>{
 assert.equal(grade("I'm ready, don't worry!",'I AM ready do not worry').accuracy,100);
 assert.equal(grade('the train is late','the bus is late').accuracy,75);
 assert.equal(grade('the train is late','the train is very late').accuracy,80);
 assert.equal(grade('the train is late','the train late').accuracy,75);
});
test('word feedback does not disclose missing words or substitutions',()=>{
 const feedback=maskedWords(grade('the train is late','the bus late'));
 assert.ok(feedback.some(x=>x.kind==='MISSING'&&x.label==='____'));
 assert.ok(feedback.some(x=>x.kind==='WRONG'&&x.label==='bus'));
 assert.ok(!feedback.some(x=>['train','is'].includes(x.label)));
});
test('wrong input stays incomplete; checking and retrying preserve first score',()=>{
 let attempt=newAttempt(lesson,'id');
 attempt=change(attempt,{answers:['I usually walk at seven.']});
 attempt=checkAnswer(attempt,lesson);
 assert.equal(completed(attempt),false);
 const first=accuracy(lesson,attempt.state,true);
 attempt=change(attempt,{answers:[lesson.sentences[0].text]});
 attempt=checkAnswer(attempt,lesson);
 assert.equal(completed(attempt),true);
 attempt=retrySentence(attempt);
 assert.equal(attempt.state.answers[0],''); assert.equal(completed(attempt),false);
 assert.equal(accuracy(lesson,attempt.state,true),first);
 attempt=change(attempt,{answers:[lesson.sentences[0].text]});attempt=checkAnswer(attempt,lesson);
 assert.equal(accuracy(lesson,attempt.state),100);assert.equal(accuracy(lesson,attempt.state,true),first);
});
test('reveal gives no first-attempt credit and marks assistance',()=>{
 const row=revealAnswer(newAttempt(lesson,'id'),lesson);
 assert.equal(row.state.assisted[0],true); assert.equal(row.state.firstAnswers[0],'');
 assert.equal(accuracy(lesson,row.state,true),0); assert.equal(accuracy(lesson,row.state),100);
});
test('remote progress does not overwrite unsynced edits and flags version conflicts',()=>{
 const local=change(newAttempt(lesson,'id'),{answers:['my draft']});
 const remote={id:'id',state:{...local.state,revision:3,answers:['remote']},updatedAt:new Date().toISOString()};
 const merged=mergeRemote(local,remote);
 assert.equal(merged.state.answers[0],'my draft');assert.equal(merged.conflict,true);
 const acknowledged=mergeRemote(local,{...remote,state:local.state});assert.equal(acknowledged.syncedRevision,local.state.revision);
 assert.equal(mergeRemote({...local,syncedRevision:local.state.revision},remote).state.answers[0],'remote');
});
