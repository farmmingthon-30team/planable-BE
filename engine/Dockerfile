# Plan-Able 엔진 내부 서비스. compose 내부망에서만 닿는다(외부 포트 없음).
FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app

COPY requirements.txt requirements-service.txt ./
RUN pip install --no-cache-dir -r requirements-service.txt

# 서비스 경로에 필요한 파일만 넣는다. 원본 3개는 고치지 않은 그대로다.
COPY engine.py welfare.py time_budget.py app.py ./

RUN groupadd --system engine && useradd --system --gid engine --no-create-home engine
USER engine

EXPOSE 8000
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
