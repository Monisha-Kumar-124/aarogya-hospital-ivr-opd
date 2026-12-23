# Multi-stage build packaging BOTH independent React apps into ONE Nginx Docker image

FROM node:22-alpine AS build-admin
WORKDIR /app/admin
COPY admin-dashboard/package.json ./
RUN npm install --no-audit --no-fund
COPY admin-dashboard/ ./
RUN npm run build

FROM node:22-alpine AS build-simulator
WORKDIR /app/simulator
COPY virtual-phone/package.json ./
RUN npm install --no-audit --no-fund
COPY virtual-phone/ ./
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build-admin /app/admin/dist /usr/share/nginx/html/admin
COPY --from=build-simulator /app/simulator/dist /usr/share/nginx/html/simulator
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
