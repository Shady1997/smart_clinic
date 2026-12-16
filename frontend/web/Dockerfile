# Build context is the repository root (see docker-compose.yml) so the shared nginx config is reachable.
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/web/package.json frontend/web/package-lock.json ./
RUN npm ci
COPY frontend/web/ .
RUN npm run build

FROM nginx:1.27-alpine
# Filled in at start by the nginx image (envsubst of /etc/nginx/templates/*.template → /etc/nginx/conf.d/).
# Defaults: Docker Compose. The Kubernetes chart overrides them with the cluster DNS and the api Service.
ENV NGINX_RESOLVER=127.0.0.11 \
    API_UPSTREAM=api:8080 \
    ORTHANC_UPSTREAM=orthanc:8042 \
    REAL_IP_FROM=172.16.0.0/12
COPY infrastructure/nginx/web.conf /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
