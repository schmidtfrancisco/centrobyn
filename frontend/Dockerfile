# syntax=docker/dockerfile:1

# =====================================================================
# Etapa 1: BUILD — Node compila Angular a archivos estáticos
# =====================================================================
FROM node:24-alpine AS build
WORKDIR /app

# 1) Primero SOLO los manifiestos de dependencias: esta capa queda
#    cacheada mientras no cambies package.json / package-lock.json.
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    npm ci --no-audit --no-fund

# 2) Después el código (cambia seguido, va al final)
COPY . .

# 3) Build de producción. Angular deja el resultado en dist/<proyecto>/browser;
#    lo movemos a una ruta fija para no depender del nombre del proyecto.
RUN npx ng build --configuration production \
 && mv dist/*/browser /app/out

# =====================================================================
# Etapa 2: RUNTIME — Nginx sin root sirviendo los estáticos
# =====================================================================
# Variante "unprivileged": corre como el usuario nginx (UID 101) y
# escucha en el 8080, porque un usuario no root no puede abrir el 80.
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/out /usr/share/nginx/html

EXPOSE 8080
# El CMD de la imagen base ya arranca nginx en primer plano
