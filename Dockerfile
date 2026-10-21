FROM python:3.13.11-slim-bookworm

WORKDIR /app
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1

COPY requirements.txt .
RUN python -m pip install --no-cache-dir -r requirements.txt

COPY python/music_recommendations ./music_recommendations
COPY data/fixture.json ./data/fixture.json
COPY tests ./tests

ENTRYPOINT ["python", "-m", "music_recommendations"]
