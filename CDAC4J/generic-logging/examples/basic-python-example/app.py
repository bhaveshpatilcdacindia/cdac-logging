from __future__ import annotations

import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "python" / "src"))

os.environ.setdefault("CDAC_LOGGING_CONFIG", str(ROOT / "examples" / "shared-logging.yaml"))

from cdac_logging import LogContext, LoggerFactory, Marker

logger = LoggerFactory.get_logger("com.cdac.example.auth.LoginService")


def main() -> None:
    with LogContext.bind(correlationId="shared-req-101", tenant="cdac"):
        logger.debug("Debug trace enabled for auth logger")
        logger.info(
            "User {} authenticated",
            "alice",
            fields={"method": "oauth2", "mfa": True},
            marker=Marker.of("AUTH"),
        )
        try:
            raise TimeoutError("identity provider timeout")
        except TimeoutError as ex:
            logger.error("Authentication failed for {}", "alice", exc_info=ex)
    LoggerFactory.reset()


if __name__ == "__main__":
    main()
