import re
from typing import Literal, Optional

from pydantic import BaseModel, field_validator

EMAIL_RE = re.compile(r"^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$")
SPECIAL_RE = re.compile(r"[!@#$%^&*()_+\-=\[\]{};':\"\\|,.<>/?`~]")

Role = Literal["student", "teacher"]
DEGREES = ["B.Tech", "BCA", "MCA", "M.Tech", "MBA"]


def validate_email(v: str) -> str:
    v = v.strip()
    if not EMAIL_RE.match(v):
        raise ValueError("Invalid email address")
    return v.lower()


def validate_password(v: str) -> str:
    if len(v) < 6:
        raise ValueError("Password must be at least 6 characters")
    if not re.search(r"[A-Z]", v):
        raise ValueError("Password needs at least one uppercase letter")
    if not SPECIAL_RE.search(v):
        raise ValueError("Password needs at least one special symbol")
    return v


def validate_phone(v: Optional[str]) -> Optional[str]:
    if v is None or v == "":
        return v
    digits = re.sub(r"[\s\-]", "", v)
    if digits.startswith("+91"):
        digits = digits[3:]
    if not re.fullmatch(r"\d{10}", digits):
        raise ValueError("Phone number must be exactly 10 digits")
    return digits


class RegisterIn(BaseModel):
    email: str
    password: str
    name: str
    role: Role = "student"

    _e = field_validator("email")(validate_email)
    _p = field_validator("password")(validate_password)


class LoginIn(BaseModel):
    email: str
    password: str

    _e = field_validator("email")(validate_email)


class GoogleLoginIn(BaseModel):
    id_token: str
    role: Role = "student"


class ResetIn(BaseModel):
    email: str
    new_password: Optional[str] = None

    _e = field_validator("email")(validate_email)


class ProfilePatch(BaseModel):
    # shared
    full_name: Optional[str] = None
    phone: Optional[str] = None
    department: Optional[str] = None
    # student
    reg_no: Optional[str] = None
    dob: Optional[str] = None
    gender: Optional[str] = None
    university: Optional[str] = None
    degree: Optional[str] = None
    specialization: Optional[str] = None
    graduation_year: Optional[int] = None
    cgpa: Optional[float] = None
    backlogs: Optional[int] = None
    reappears: Optional[int] = None
    skills: Optional[list[str]] = None
    languages: Optional[list[str]] = None
    tools: Optional[list[str]] = None
    soft_skills: Optional[list[str]] = None
    preferred_roles: Optional[list[str]] = None
    github: Optional[str] = None
    linkedin: Optional[str] = None
    portfolio: Optional[str] = None
    # teacher
    employee_id: Optional[str] = None
    designation: Optional[str] = None
    institutional_email: Optional[str] = None
    qualification: Optional[str] = None
    research: Optional[list[str]] = None
    experience_years: Optional[int] = None
    subjects: Optional[list[str]] = None
    cabin: Optional[str] = None

    @field_validator("phone")
    @classmethod
    def _phone(cls, v):
        return validate_phone(v)

    @field_validator("institutional_email")
    @classmethod
    def _iemail(cls, v):
        return validate_email(v) if v else v

    @field_validator("experience_years")
    @classmethod
    def _exp(cls, v):
        if v is not None and not (0 <= v <= 60):
            raise ValueError("Years of experience must be between 0 and 60")
        return v

    @field_validator("cgpa")
    @classmethod
    def _cgpa(cls, v):
        if v is not None and not (0 <= v <= 10):
            raise ValueError("CGPA must be between 0 and 10")
        return v

    @field_validator("degree")
    @classmethod
    def _degree(cls, v):
        if v and v not in DEGREES:
            raise ValueError(f"Degree must be one of {DEGREES}")
        return v


class RoleChangeIn(BaseModel):
    role: Role


class DriveIn(BaseModel):
    company: str
    title: str = "Campus Drive"
    package: str = ""
    deadline: str  # YYYY-MM-DD
    category: Literal["IT", "Core", "Analytics", "Other"] = "IT"
    min_cgpa: float = 0
    max_backlogs: int = 0
    max_reappears: int = 0
    allowed_departments: list[str] = []
    passing_year: Optional[int] = None
    syllabus: list[str] = []
    description: str = ""


class AskIn(BaseModel):
    question: str
    session_id: Optional[str] = None
    document_id: Optional[str] = None  # ground the answer in one of the user's own uploads


class QuizIn(BaseModel):
    document_id: Optional[str] = None
    topic: str = ""
    num_questions: int = 5
    difficulty: Literal["Easy", "Medium", "Hard"] = "Medium"


class AttemptIn(BaseModel):
    answers: dict[str, int]


class MessageIn(BaseModel):
    text: str


class TaskIn(BaseModel):
    title: str
    due: Optional[str] = None
    priority: Literal["High", "Medium", "Low"] = "Medium"


class TaskPatch(BaseModel):
    title: Optional[str] = None
    due: Optional[str] = None
    priority: Optional[Literal["High", "Medium", "Low"]] = None
    status: Optional[Literal["Pending", "Completed"]] = None


class NoticeIn(BaseModel):
    title: str
    body: str = ""
    deadline: Optional[str] = None  # YYYY-MM-DD, used as due date for suggested tasks
    kind: Literal["notice", "drive", "document"] = "notice"


TIME_RE = re.compile(r"^([01]\d|2[0-3]):[0-5]\d$")


class MeetingIn(BaseModel):
    teacher_id: str
    date: str  # YYYY-MM-DD
    time: str  # HH:MM (24h)
    purpose: str = ""

    @field_validator("time")
    @classmethod
    def _t(cls, v):
        if not TIME_RE.match(v):
            raise ValueError("time must be HH:MM (24h)")
        return v


class MeetingPatch(BaseModel):
    status: Literal["Accepted", "Declined", "Cancelled"]
    date: Optional[str] = None
    time: Optional[str] = None
    note: str = ""

    @field_validator("time")
    @classmethod
    def _t(cls, v):
        if v is not None and not TIME_RE.match(v):
            raise ValueError("time must be HH:MM (24h)")
        return v
