VERDICT: GO — edit to frozen 1.json fails the freeze check

### freeze bites on main
- utc: 2026-12-28T13:26:52Z
- git: 928eee8-dirty

$ sh -c cd "$TMPDIR/markora-freeze" && bash scripts/schema-freeze-check.sh; echo "FREEZE-PROOF exit=$?"

```text
CHANGED: shared/schemas/com.markxailabs.markora.db.VaultDatabase/1.json
SCHEMA-FREEZE: FAIL a schema already on main was edited; bump the version and add a MigrationTest case
FREEZE-PROOF exit=1
```
exit=0

