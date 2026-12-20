#!/usr/bin/env python3
"""Static regression checks for Practice JDBC shutdown/callback lifecycle."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
db = (ROOT / "practice/src/main/java/dev/nexus/practice/Database.java").read_text(encoding="utf-8")
practice = (ROOT / "practice/src/main/java/dev/nexus/practice/Practice.java").read_text(encoding="utf-8")

assert "private boolean closed;" in db
assert "private synchronized <T> CompletableFuture<T> submit" in db
assert "if (closed) return CompletableFuture.failedFuture" in db
assert "catch (RejectedExecutionException ex)" in db
assert "synchronized void close()" in db
assert "if (closed) return;" in db
assert "executor.execute(this::closeQuietly);" in db
assert "finally {\n            executor.shutdown();" in db
assert "db.init().whenComplete((v, ex) -> sync(() -> {" in practice
assert "Shutdown raced the callback" in practice
print("practice database lifecycle: PASS")
