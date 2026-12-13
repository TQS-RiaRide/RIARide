# Edge proxy of the deployed stacks (infra/compose.deploy.yaml). Stable nginx line, pinned by
# digest; Dependabot (docker) proposes updates. apk upgrade applies the Alpine fixes the upstream
# image does not carry yet, so the Trivy scan in Publish passes.
FROM nginx:1.30-alpine@sha256:f0727776f9401cbf050049551a438f4a5343b007220b14c9432af54a0bb9a849
RUN apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
