"""Shared Pydantic types and IELTS band validation."""

from __future__ import annotations

from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field, field_validator


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class ApiModel(BaseModel):
    model_config = ConfigDict(
        extra="forbid",
        populate_by_name=True,
        serialize_by_alias=True,
    )


Band = Annotated[float, Field(ge=0.0, le=9.0)]
Confidence = Annotated[float, Field(ge=0.0, le=1.0)]


class BandModel(StrictModel):
    @field_validator("*", mode="after")
    @classmethod
    def validate_half_band(cls, value):
        if isinstance(value, float) and abs(value * 2 - round(value * 2)) > 1e-9:
            raise ValueError("IELTS bands must use 0.5 increments")
        return value
