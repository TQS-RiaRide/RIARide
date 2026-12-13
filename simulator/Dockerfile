FROM python:3.13-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/app/src

WORKDIR /app

# Debian fixes published after the base image was built, so Publish's Trivy scan passes.
RUN apt-get update && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
# Wheels only, so no setup script runs, and every file is checked against its hash.
# pip is removed afterwards: the simulator does not need it at run time, and the packages it
# vendors (urllib3, msgpack, pkg_resources from setuptools) had HIGH CVEs in the Trivy scan.
RUN pip install --no-cache-dir --only-binary :all: --require-hashes -r requirements.txt \
    && pip uninstall -y pip

COPY src ./src
# Readable by the unprivileged user below, whatever the permissions on the host.
RUN chmod -R a+rX /app

# Run as an unprivileged user.
RUN useradd --system --no-create-home simulator
USER simulator

CMD ["python", "-m", "riaride_simulator"]
