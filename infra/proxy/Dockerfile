# Edge proxy of the deployed stacks (infra/compose.deploy.yaml). Stable nginx line, pinned by
# digest; Dependabot (docker) proposes updates. apk upgrade applies the Alpine fixes the upstream
# image does not carry yet, so the Trivy scan in Publish passes.
FROM nginx:1.31-alpine@sha256:15306c4d74667b1bc983f3683fd35331b2eceb1325c860df6905b568b3a0ebbb
RUN apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
# Runs as the unprivileged nginx user (Sonar docker:S6471): no master process as root, so the
# user directive goes and the pid file and cache directories move to what nginx can write.
# Port 443 still works because Docker lets container processes bind it (the host sysctl
# net.ipv4.ip_unprivileged_port_start only limits the published host port).
RUN sed -i -e '/^user /d' -e 's#^pid .*#pid /tmp/nginx.pid;#' /etc/nginx/nginx.conf \
 && chown -R nginx:nginx /var/cache/nginx
USER nginx
