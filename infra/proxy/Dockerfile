# Edge proxy of the deployed stacks (infra/compose.deploy.yaml). Stable nginx line, pinned by
# digest; Dependabot (docker) proposes updates. apk upgrade applies the Alpine fixes the upstream
# image does not carry yet, so the Trivy scan in Publish passes.
FROM nginx:1.31-alpine@sha256:15306c4d74667b1bc983f3683fd35331b2eceb1325c860df6905b568b3a0ebbb
RUN apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
