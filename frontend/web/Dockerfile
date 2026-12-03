# Build context is the repository root (see docker-compose.yml) so the shared nginx config is reachable.
FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/web/package.json frontend/web/package-lock.json ./
RUN npm ci
COPY frontend/web/ .
RUN npm run build

FROM nginx:1.27-alpine
COPY infrastructure/nginx/web.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
