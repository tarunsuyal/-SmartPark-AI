FROM python:3.12-slim-bookworm
WORKDIR /app
ENV YOLO_CONFIG_DIR=/tmp OMP_NUM_THREADS=2
RUN apt-get update && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1 curl ca-certificates && rm -rf /var/lib/apt/lists/*
COPY requirements.txt .
RUN pip install --no-cache-dir torch==2.8.0 torchvision==0.23.0 --index-url https://download.pytorch.org/whl/cpu && pip install --no-cache-dir -r requirements.txt
RUN curl --fail --location --retry 3 https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11n.pt -o yolo11n.pt && echo "0ebbc80d4a7680d14987a577cd21342b65ecfd94632bd9a8da63ae6417644ee1  yolo11n.pt" | sha256sum -c -
COPY app.py .
USER 10001
CMD ["uvicorn","app:app","--host","0.0.0.0","--port","8001"]
