"""관리자 비밀번호를 .env에 넣을 해시로 바꾼다 (#93). 비밀번호는 화면에 보이지 않고 어디에도 저장되지 않는다.

사용법 (저장소 루트에서):
    python -m pip install argon2-cffi
    python backend/scripts/hash_password.py

Argon2id 해시($argon2id$v=19$...)를 base64로 감싼다. docker compose가 .env의 $를 변수로 바꾸기 때문.
메모리 19MiB, 반복 2번, 병렬 1 (OWASP 권장 최소값). AdminSecurityConfig가 풀어서 확인한다.
"""
import base64
import getpass
import sys

from argon2 import PasswordHasher

MIN_LENGTH = 12


def hash_password(password: str) -> str:
    hasher = PasswordHasher(time_cost=2, memory_cost=19_456, parallelism=1)
    return base64.b64encode(hasher.hash(password).encode()).decode()


if __name__ == "__main__":
    password = getpass.getpass("관리자 비밀번호 (화면에 안 보여요): ")
    if len(password) < MIN_LENGTH:
        sys.exit(f"비밀번호는 {MIN_LENGTH}자 이상으로 정해 주세요.")
    if getpass.getpass("한 번 더: ") != password:
        sys.exit("두 비밀번호가 달라요. 다시 실행해 주세요.")
    print("ADMIN_PASSWORD_HASH=" + hash_password(password))
