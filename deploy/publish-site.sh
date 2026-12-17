#!/bin/sh
# 화면 이미지 안에서 실행: /dist를 /srv/site/releases/<시각>에 복사하고 current 링크를 바꿈.
# Caddy는 /srv/site/current를 보므로 다음 요청부터 새 화면이 나감. 최근 3개만 남김.
set -eu
release="/srv/site/releases/$(date +%Y%m%d%H%M%S)"
mkdir -p "$release"
cp -r /dist/. "$release/"
ln -sfn "$release" /srv/site/current
cd /srv/site/releases && ls -1 | sort -r | tail -n +4 | xargs -r rm -rf
echo "화면 배포: $release"
