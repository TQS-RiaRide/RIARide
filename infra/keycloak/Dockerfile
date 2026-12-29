# Keycloak with the RiaRide login theme: the frontend's own components, packed by Keycloakify
# (frontend/src/keycloak-theme). Built from the frontend folder, see infra/compose.yaml.

FROM node:26-alpine AS theme
# Keycloakify packs the theme jar with Maven.
RUN apk add --no-cache maven openjdk21-jdk
WORKDIR /app
COPY package.json package-lock.json ./
# No dependency needs an install script, so none is allowed to run.
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build:keycloak-theme

FROM quay.io/keycloak/keycloak:26.8.4-2 AS keycloak-base

# Keycloak's image has no package manager, so the OS fixes it does not carry yet (Trivy fails
# Publish on a fixed HIGH) are applied to a copy of its root file system with Red Hat's UBI,
# which has dnf. Only the files of the updated packages and the package database are copied back.
FROM registry.access.redhat.com/ubi9/ubi@sha256:35c93b76060e80aa3c44d2581b35e8d8bc1273e49af5fcb26de3ddf0c8d2c61c AS os-fixes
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

FROM keycloak-base
USER 0
COPY --from=os-fixes /delta/ /
# Guava before 33.7.2 has a HIGH vulnerability. The base image carries 33.7.2 since Keycloak 26.8.3;
# a bump that brings an older or different Guava fails the build here instead of shipping it.
RUN test "$(ls /opt/keycloak/lib/lib/main | grep -i 'com.google.guava.guava-')" = "com.google.guava.guava-33.7.2-jre.jar" \
    || { echo "Expected the only Guava jar to be 33.7.2-jre, check the Keycloak base image" >&2; exit 1; }
COPY --from=theme /app/dist_keycloak/riaride-keycloak-theme.jar /opt/keycloak/providers/
# Keycloak's own unprivileged user, as in the base image.
USER 1000
# Smoke test: a broken glibc overlay fails the build, not the deploy.
RUN /opt/keycloak/bin/kc.sh --version
