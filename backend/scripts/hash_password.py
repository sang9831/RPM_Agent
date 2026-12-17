"""관리자 비밀번호를 .env에 넣을 해시로 바꾼다 (#93). 비밀번호는 화면에 보이지 않고 어디에도 저장되지 않는다.

사용법 (저장소 루트에서):
    python backend/scripts/hash_password.py

Spring Security의 Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()과 같은 형식: hex(salt 16바이트 + 해시 32바이트)
"""
import getpass
import hashlib
import os
import sys

MIN_LENGTH = 12


def hash_password(password: str, salt: bytes) -> str:
    return (salt + hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, 310_000, 32)).hex()


if __name__ == "__main__":
    password = getpass.getpass("관리자 비밀번호 (화면에 안 보여요): ")
    if len(password) < MIN_LENGTH:
        sys.exit(f"비밀번호는 {MIN_LENGTH}자 이상으로 정해 주세요.")
    if getpass.getpass("한 번 더: ") != password:
        sys.exit("두 비밀번호가 달라요. 다시 실행해 주세요.")
    print("ADMIN_PASSWORD_HASH=" + hash_password(password, os.urandom(16)))
