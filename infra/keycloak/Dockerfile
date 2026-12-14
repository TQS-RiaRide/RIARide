# Keycloak with the RiaRide login theme: the frontend's own components, packed by Keycloakify
# (frontend/src/keycloak-theme). Built from the frontend folder, see infra/compose.yaml.

FROM node:24-alpine AS theme
# Keycloakify packs the theme jar with Maven.
RUN apk add --no-cache maven openjdk21-jdk
WORKDIR /app
COPY package.json package-lock.json ./
# No dependency needs an install script, so none is allowed to run.
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build:keycloak-theme

FROM quay.io/keycloak/keycloak:26.8.2 AS keycloak-base

# Keycloak's image has no package manager, so the OS fixes it does not carry yet (Trivy fails
# Publish on a fixed HIGH) are applied to a copy of its root file system with Red Hat's UBI,
# which has dnf. Only the files of the updated packages and the package database are copied back.
FROM registry.access.redhat.com/ubi9/ubi@sha256:74ca8632a1b3464c19ba51a1c3570c6fc0f44e2559c4a2509ac6eec8e6a9c160 AS os-fixes
COPY --from=keycloak-base / /mnt/kc
RUN dnf -y --installroot=/mnt/kc --releasever=9 --setopt=install_weak_deps=false \
        --setopt=tsflags=nodocs update glibc glibc-common glibc-langpack-en \
    && mkdir -p /delta/var/lib \
    && cp -a /mnt/kc/var/lib/rpm /delta/var/lib/rpm \
    && cp -a /mnt/kc/etc/ld.so.cache /delta/etc-ld.so.cache \
    && rpm --root /mnt/kc -ql glibc glibc-common glibc-langpack-en | while read -r f; do \
         if [ -e "/mnt/kc$f" ] || [ -L "/mnt/kc$f" ]; then \
           if [ -L "/mnt/kc$f" ] || [ ! -d "/mnt/kc$f" ]; then \
             dir=$(realpath -m "/mnt/kc$(dirname "$f")"); rel="${dir#/mnt/kc}"; \
             mkdir -p "/delta$rel" && cp -a "/mnt/kc$rel/$(basename "$f")" "/delta$rel/"; \
           fi; \
         fi; \
       done \
    && mkdir -p /delta/etc && mv /delta/etc-ld.so.cache /delta/etc/ld.so.cache

# Keycloak ships Guava 33.6.0, which has a HIGH vulnerability fixed in 33.7.2; the checksum is the
# one Maven Central publishes. Remove this stage once the base image carries a fixed Guava.
FROM registry.access.redhat.com/ubi9/ubi@sha256:74ca8632a1b3464c19ba51a1c3570c6fc0f44e2559c4a2509ac6eec8e6a9c160 AS guava
ARG GUAVA_VERSION=33.7.2-jre
ARG GUAVA_SHA256=b530942257fb935f8b2cfaa5f8eb5bd59c555fd8e8d01b8ce98912e077ea606c
RUN curl -fsSL --proto '=https' --tlsv1.2 -o /guava.jar "https://repo1.maven.org/maven2/com/google/guava/guava/${GUAVA_VERSION}/guava-${GUAVA_VERSION}.jar" \
    && echo "${GUAVA_SHA256}  /guava.jar" | sha256sum -c -

FROM keycloak-base
USER 0
COPY --from=os-fixes /delta/ /
# Keycloak's class path names the jar file, so the new Guava keeps the old file name. If a Keycloak
# bump changes the Guava file name, this fails the build instead of leaving a second, stale jar.
RUN test -f /opt/keycloak/lib/lib/main/com.google.guava.guava-33.6.0-jre.jar \
    || { echo "Base image has no Guava 33.6.0: remove or update the guava stage" >&2; exit 1; }
COPY --from=guava --chown=1000:0 /guava.jar /opt/keycloak/lib/lib/main/com.google.guava.guava-33.6.0-jre.jar
COPY --from=theme /app/dist_keycloak/riaride-keycloak-theme.jar /opt/keycloak/providers/
# Keycloak's own unprivileged user, as in the base image.
USER 1000
# Smoke test: a broken glibc or Guava overlay fails the build, not the deploy.
RUN /opt/keycloak/bin/kc.sh --version
