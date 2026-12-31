from dotenv import load_dotenv
from .config import Settings
from .server import run


def main() -> None:
    load_dotenv()
    run(Settings.from_env())


if __name__ == "__main__":
    main()
