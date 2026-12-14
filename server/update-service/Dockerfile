FROM python:3.13-slim
WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt && useradd --create-home resonance && mkdir /data && chown resonance /data
COPY service.py .
USER resonance
ENV DATA_DIR=/data
CMD ["gunicorn","-w","2","-t","180","--bind","0.0.0.0:8080","service:create_app()"]