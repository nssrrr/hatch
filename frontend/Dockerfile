# Builds the Angular app and serves it with Caddy. Used on staging (infra/docker-compose.staging.yml),
# where Caddy also handles HTTPS and forwards /api, /ws and /webhooks to the gateway (infra/staging/Caddyfile).

FROM node:24-alpine AS build
ENV NG_CLI_ANALYTICS=false
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npx ng build

FROM caddy:2-alpine
COPY --from=build /app/dist/hatch-web/browser /srv
