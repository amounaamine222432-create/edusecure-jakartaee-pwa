FROM nginxinc/nginx-unprivileged:1.29-alpine

COPY deployment/docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY frontend/pwa/ /usr/share/nginx/html/

EXPOSE 8080

