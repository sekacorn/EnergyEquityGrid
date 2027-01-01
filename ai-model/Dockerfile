FROM python:3.11-slim

WORKDIR /app

# Install system dependencies
RUN apt-get update && apt-get install -y \
    gcc \
    g++ \
    && rm -rf /var/lib/apt/lists/*

# Copy requirements and install Python dependencies
COPY requirements.txt .
# CPU by default. Set --build-arg TORCH_VARIANT=gpu for the standard PyPI build.
ARG TORCH_VARIANT=cpu
RUN if [ "$TORCH_VARIANT" = cpu ]; then \
        python -m pip install --no-cache-dir --no-deps --index-url https://download.pytorch.org/whl/cpu \
            "$(grep '^torch==' requirements.txt | tr -d '\r')+cpu"; \
    elif [ "$TORCH_VARIANT" != gpu ]; then exit 1; fi && \
    python -m pip install --no-cache-dir -r requirements.txt && python -m pip check

# Copy application code
COPY energy_predictor.py .
# Mount the verified model.pt at runtime when trained weights are available.

# Expose port
EXPOSE 8083

# Run the application
CMD ["uvicorn", "energy_predictor:app", "--host", "0.0.0.0", "--port", "8083"]
