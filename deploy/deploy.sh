#!/usr/bin/env bash
# blue-green 무중단 배포 (#35). 서버의 배포 폴더에서 실행: TAG=<이미지 태그> ./deploy.sh
#  1) 새 이미지 받기
#  2) 지금 쉬는 색(blue/green)을 새 이미지로 띄우고 /api/health가 UP이 될 때까지 기다림
#  3) 새 화면 파일 반영 (current 링크만 바꿈), Caddy 설정 다시 읽기 (연결 안 끊김)
#  4) 옛 색을 graceful shutdown으로 내림 (처리 중인 요청은 끝냄)
# 새 쪽이 안 뜨면 옛 쪽을 그대로 두고 실패로 끝남.
set -euo pipefail
cd "$(dirname "$0")"
export TAG="${TAG:-latest}"
compose() { docker compose "$@"; }
running() { [ -n "$(compose ps -q --status running "$1" 2>/dev/null)" ]; }

if running backend-blue; then
  old=backend-blue; new=backend-green
elif running backend-green; then
  old=backend-green; new=backend-blue
else
  old=""; new=backend-blue
fi
echo "== 배포 TAG=$TAG: ${old:-(없음)} → $new"

compose pull "$new" caddy
compose --profile publish pull web
compose up -d caddy        # 처음이면 띄우고, 이미 떠 있고 바뀐 게 없으면 그대로

compose up -d --no-deps --force-recreate "$new"
echo "== $new 상태 확인 대기"
ok=0
for _ in $(seq 1 60); do
  if compose exec -T caddy wget -qO- "http://$new:8080/api/health" 2>/dev/null | grep -q '"UP"'; then
    ok=1; break
  fi
  sleep 3
done
if [ "$ok" != 1 ]; then
  echo "!! $new가 3분 안에 뜨지 않아 배포를 멈춥니다. ${old:-이전 버전} 그대로 유지" >&2
  compose logs --tail 100 "$new" >&2 || true
  compose stop "$new" || true
  exit 1
fi

compose --profile publish run --rm web
compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile

if [ -n "$old" ]; then
  echo "== $old 내림 (처리 중인 요청을 끝낼 때까지 최대 80초)"
  compose stop "$old"
fi
docker image prune -f > /dev/null
echo "== 완료: $new ($TAG)"
