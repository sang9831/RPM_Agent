# syntax=docker/dockerfile:1
# 화면 이미지 (#35). 빌드 컨텍스트는 저장소 루트: docker build -f frontend/Dockerfile .
# 웹서버가 아니라 빌드 결과(dist)만 담은 작은 이미지입니다. 배포 때 한 번 실행해서
# Caddy가 보는 볼륨에 새 버전을 복사하고 current 링크만 바꿉니다 → Caddy를 재시작하지 않아 끊김이 없음.

FROM --platform=$BUILDPLATFORM node:22-alpine AS build
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# 카카오맵 JavaScript 키: 도메인 제한을 건 공개 키라 빌드에 넣어도 됨 (서버 키는 절대 넣지 않음)
ARG VITE_KAKAO_JS_KEY=
ENV VITE_KAKAO_JS_KEY=$VITE_KAKAO_JS_KEY
# Supabase 로그인 (#122): 주소와 anon(공개) 키. 비우면 화면의 로그인 기능이 꺼짐. service_role 키는 절대 넣지 않음
ARG VITE_SUPABASE_URL=
ENV VITE_SUPABASE_URL=$VITE_SUPABASE_URL
ARG VITE_SUPABASE_ANON_KEY=
ENV VITE_SUPABASE_ANON_KEY=$VITE_SUPABASE_ANON_KEY
RUN npm run build

FROM busybox:1.37
COPY --from=build /src/dist /dist
COPY deploy/publish-site.sh /publish-site.sh
CMD ["sh", "/publish-site.sh"]
