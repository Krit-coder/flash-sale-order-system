############ Stage 1: build the Angular app ############
FROM node:24-alpine AS build
WORKDIR /app

# install dependencies first: this layer is reused until package*.json changes
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npx ng build --configuration production

############ Stage 2: serve the static files with Nginx ############
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
