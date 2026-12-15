FROM node:24-alpine AS build
WORKDIR /app
COPY package.json ./
RUN npm install
COPY . .
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
# Where /api/ goes: scheme, host and port, no trailing slash. The default is the docker compose service.
ENV GATEWAY_URL=http://gateway-service:8080
# The entrypoint then exports NGINX_LOCAL_RESOLVERS, and envsubst replaces only these two names.
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
ENV NGINX_ENVSUBST_FILTER='^(GATEWAY_URL|NGINX_LOCAL_RESOLVERS)$'
COPY default.conf.template /etc/nginx/templates/default.conf.template
EXPOSE 80
