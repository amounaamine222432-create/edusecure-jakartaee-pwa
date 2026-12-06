FROM nginxinc/nginx-unprivileged:1.29-alpine

COPY deployment/docker/nginx-split-ci.conf /etc/nginx/conf.d/default.conf

COPY deployment/docker/nginx-iam-proxy.inc /etc/nginx/edusecure-iam-proxy.inc

EXPOSE 8080
