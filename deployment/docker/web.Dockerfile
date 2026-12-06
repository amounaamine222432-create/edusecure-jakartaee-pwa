FROM nginxinc/nginx-unprivileged:1.29-alpine

COPY deployment/docker/nginx.conf /etc/nginx/conf.d/default.conf
# PWA resources are served exclusively by WildFly.

EXPOSE 8080

