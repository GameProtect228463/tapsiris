"""Run interactively on a trusted administrator workstation."""
from getpass import getpass
from argon2 import PasswordHasher

if __name__ == "__main__":
    value = getpass()
    if not value or value != getpass("Repeat: "):
        raise SystemExit("Empty or mismatched password")
    print(PasswordHasher().hash(value))
