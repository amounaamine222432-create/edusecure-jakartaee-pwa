
set $edusecure_cache_policy "no-store";

proxy_pass https://iam:8443;

proxy_ssl_protocols TLSv1.3;
proxy_ssl_server_name on;
proxy_ssl_name iam;

proxy_ssl_verify on;
proxy_ssl_verify_depth 2;
proxy_ssl_trusted_certificate /run/tls/iam-ca.pem;

proxy_set_header Host iam;

proxy_set_header X-Forwarded-For $remote_addr;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-Host $host;
proxy_set_header X-Forwarded-Proto $scheme;

proxy_set_header Forwarded "";
proxy_set_header X-EduSecure-Service-Token "";
proxy_set_header X-Forwarded-User "";
proxy_set_header X-Forwarded-Roles "";

proxy_connect_timeout 3s;
proxy_read_timeout 15s;
