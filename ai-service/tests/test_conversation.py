import copy
import io
import json
import wave
from types import SimpleNamespace

import numpy as np
import pytest
from flask import Flask
from pydantic import ValidationError as SchemaError
from ielts_ai.conversation.catalog import SCENARIOS, LEVELS
from ielts_ai.conversation.service import evaluate, Reply, Coaching
from ielts_ai.errors import ModelResponseError, ValidationError
from ielts_ai.routes.conversation import blueprint


class FakeLlm:
    def __init__(self, result=None): self.calls=[]; self.result=result
    def complete_structured(self, system, user, schema, **kwargs):
        self.calls.append((system,json.loads(user),kwargs))
        result=self.result or ({"reply":"Certainly. Which size would you like?", "objective_updates":[]} if schema is Reply else
            {"strengths":["Bạn đã thể hiện ý muốn gọi món."],"corrections":[{"turn_id":"t1","original":"I want coffee","improved":"I'd like a coffee, please.","explanation":"Lịch sự hơn khi gọi món."}],"vocabulary":[{"term":"order","meaning":"gọi món","example":"I'd like to order a coffee."}],"retry_comparison":""})
        return SimpleNamespace(value=schema.model_validate(result))


def payload(**kwargs):
    return dict(scenario_id="cafe",level="EASY",action="TURN",turns=[],text="I want coffee",turn_id="t1",**kwargs)


@pytest.mark.parametrize("scenario",SCENARIOS,ids=lambda item:item["id"])
@pytest.mark.parametrize("level",list(LEVELS))
@pytest.mark.parametrize("utterance",["I'd like some help, please.","Could you explain that again?","Actually, there is a problem."])
def test_all_45_scenario_level_branches_build_role_and_level_context(scenario,level,utterance):
    llm=FakeLlm(); data=payload(); data.update(scenario_id=scenario["id"],level=level,text=utterance)
    value=evaluate(llm,data)
    assert value["reply"]
    prompt,context,settings=llm.calls[0]
    assert scenario["role"] in prompt and LEVELS[level] in prompt
    assert context["request"]["text"]==utterance
    assert settings["max_tokens"]==500
    assert len(llm.calls)==1


def test_objective_requires_real_quote_real_turn_and_known_objective():
    for changes in ({"quote":"never said"},{"evidence_turn_id":"forged"},{"objective_id":"invented"}):
        item={"objective_id":"order","evidence_turn_id":"t1","quote":"coffee",**changes}
        with pytest.raises(ModelResponseError): evaluate(FakeLlm({"reply":"Sure.","objective_updates":[item]}),payload())
    result=evaluate(FakeLlm({"reply":"Sure.","objective_updates":[{"objective_id":"order","evidence_turn_id":"t1","quote":"coffee"}]}),payload())
    assert len(result["objective_updates"])==1


@pytest.mark.parametrize("action",["HINT","REPHRASE"])
def test_help_never_counts_as_learner_evidence(action):
    data=payload();data.update(action=action,turns=[{"id":"t1","text":"I want coffee"}])
    llm=FakeLlm({"reply":"I'd like coffee, please.","objective_updates":[{"objective_id":"order","evidence_turn_id":"t1","quote":"coffee"}]})
    assert evaluate(llm,data)["objective_updates"]==[]


@pytest.mark.parametrize("action",["COACH","FINISH","RETRY"])
def test_coach_uses_original_turn_evidence_and_never_claims_audio_assessment(action):
    data=payload(); data.update(action=action,target_id="t1",turns=[{"id":"t1","text":"I want coffee"}],retry_text="I'd like a coffee, please.")
    llm=FakeLlm(); value=evaluate(llm,data)
    assert value["audio_assessed"] is False
    assert "pronunciation" in llm.calls[0][0]
    assert value["corrections"][0]["original"] in data["turns"][0]["text"]


def test_fabricated_coach_evidence_is_rejected():
    result={"strengths":[],"corrections":[{"turn_id":"t1","original":"He goes home","improved":"He went home","explanation":"Changed"}],"vocabulary":[]}
    data=payload();data.update(action="COACH",target_id="t1",turns=[{"id":"t1","text":"I want coffee"}])
    with pytest.raises(ModelResponseError):evaluate(FakeLlm(result),data)


@pytest.mark.parametrize("change",[{"level":"UNKNOWN"},{"action":"DELETE_ALL"},{"text":"x"*1501},{"turns":[{"id":str(i),"text":"hello"} for i in range(11)]},{"user_id":7}])
def test_invalid_schema_never_calls_provider(change):
    llm=FakeLlm();data=payload();data.update(change)
    with pytest.raises(SchemaError): evaluate(llm,data)
    assert not llm.calls


def client():
    app=Flask(__name__)
    app.extensions['ielts_runtime']=SimpleNamespace(llm=FakeLlm(),transcriber=SimpleNamespace(transcribe=lambda path:{"text":"I'd like coffee.","asr_confidence":.9}))
    app.register_blueprint(blueprint)
    return app.test_client()


def wav(seconds=1,silent=False):
    values=np.zeros(int(seconds*16000)) if silent else .12*np.sin(np.arange(int(seconds*16000))*2*np.pi*220/16000)
    stream=io.BytesIO()
    with wave.open(stream,'wb') as handle:
        handle.setnchannels(1);handle.setsampwidth(2);handle.setframerate(16000);handle.writeframes((values*32767).astype('<i2').tobytes())
    stream.seek(0);return stream


def test_internal_routes_reject_external_client():
    assert client().get('/internal/conversation/catalog',environ_base={'REMOTE_ADDR':'192.0.2.1'}).status_code==403


def test_catalog_and_valid_audio():
    c=client(); assert len(c.get('/internal/conversation/catalog').json['scenarios'])==5
    result=c.post('/internal/conversation/transcribe',data={'audio':(wav(),'test.wav')})
    assert result.status_code==200 and result.json['text']


@pytest.mark.parametrize('seconds,silent',[(.1,False),(61,False),(1,True)])
def test_rejects_short_long_silent_audio(seconds,silent):
    assert client().post('/internal/conversation/transcribe',data={'audio':(wav(seconds,silent),'test.wav')}).status_code==422


def test_missing_corrupt_and_oversized_audio():
    c=client()
    assert c.post('/internal/conversation/transcribe').status_code==400
    assert c.post('/internal/conversation/transcribe',data={'audio':(io.BytesIO(b'bad'),'test.wav')}).status_code in (422,502)
    assert c.post('/internal/conversation/transcribe',data={'audio':(io.BytesIO(b'x'*(8*1024*1024+1)),'test.wav')}).status_code==413


def test_route_exposes_timings_and_schema_failure():
    c=client(); result=c.post('/internal/conversation/respond',json=payload())
    assert result.status_code==200 and 'llm' in result.json['timings_ms']
    assert c.post('/internal/conversation/respond',json={}).status_code==400


def test_voice_client_limits_repairs_to_one():
    from ielts_ai.conversation.client import ConversationLlmClient
    from unittest.mock import Mock
    client=object.__new__(ConversationLlmClient)
    client.complete=Mock(side_effect=['bad JSON','{"reply":"Hello!","objective_updates":[]}'])
    result=client.complete_structured('system','input',Reply,max_tokens=500)
    assert result.attempt_count==2 and result.repaired
    assert client.complete.call_count==2
    client.complete=Mock(return_value='still invalid')
    with pytest.raises(ModelResponseError):client.complete_structured('system','input',Reply)
    assert client.complete.call_count==2


def test_mascot_feedback_cue_is_optional_enum_and_not_a_band():
    assert Coaching.model_validate({"strengths":[],"corrections":[],"vocabulary":[]}).feedback_tone=="NEUTRAL"
    for tone in ("CELEBRATE","PLEASED","NEUTRAL","ENCOURAGE"):
        assert Coaching.model_validate({"strengths":[],"corrections":[],"vocabulary":[],"feedback_tone":tone}).feedback_tone==tone
    with pytest.raises(SchemaError):Coaching.model_validate({"strengths":[],"corrections":[],"vocabulary":[],"feedback_tone":"BAD_STUDENT"})


def test_admin_scenario_snapshot_is_used_for_role_and_objectives():
    spec={"id":"airport","title":"Sân bay","role":"airport check-in agent","description":"Check in for a flight.","opening":"Where are you flying today?","objectives":[{"id":"destination","label":"Nêu điểm đến"}]}
    data=payload();data.update(scenario_id="airport",scenario_spec=spec)
    llm=FakeLlm();evaluate(llm,data)
    assert "airport check-in agent" in llm.calls[0][0]
    assert llm.calls[0][1]["scenario"]["opening"]==spec["opening"]
    data["scenario_spec"]={**spec,"id":"other"}
    rejected=FakeLlm()
    with pytest.raises(ValidationError):evaluate(rejected,data)
    assert not rejected.calls
