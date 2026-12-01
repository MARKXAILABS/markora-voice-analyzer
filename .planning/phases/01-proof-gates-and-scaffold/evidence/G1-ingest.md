VERDICT: PENDING — official route not yet run by the operator

### plaud-probe metadata-only
- utc: 2026-12-01T22:33:05Z
- probe: tools/plaud-probe/probe.py sha256=cdb73b62481e257077f40bfd7c9f0234998625ec6e01b0421ea0e5c90a90d56d
- argv: --metadata-only --evidence .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
- git: 3b6ebbd

FACT metadata.authorization_server.issuer: https://mcp.plaud.ai/
FACT metadata.authorization_server.authorization_endpoint: https://mcp.plaud.ai/authorize
FACT metadata.authorization_server.response_types_supported: ["code"]
FACT metadata.authorization_server.code_challenge_methods_supported: ["S256"]
FACT metadata.authorization_server.token_endpoint: https://mcp.plaud.ai/token
FACT metadata.authorization_server.token_endpoint_auth_methods_supported: ["client_secret_basic","client_secret_post","none"]
FACT metadata.authorization_server.grant_types_supported: ["authorization_code","refresh_token"]
FACT metadata.authorization_server.revocation_endpoint: https://mcp.plaud.ai/revoke
FACT metadata.authorization_server.revocation_endpoint_auth_methods_supported: ["client_secret_post"]
FACT metadata.authorization_server.registration_endpoint: https://mcp.plaud.ai/register
FACT metadata.protected_resource.resource: https://mcp.plaud.ai/mcp
FACT metadata.protected_resource.authorization_servers: ["https://mcp.plaud.ai/"]
FACT metadata.protected_resource.resource_name: Plaud MCP Server
FACT metadata.protected_resource.bearer_methods_supported: ["header"]
FACT metadata.health: HTTP 200 {"status":"ok","build_id":"5fe4062","version":"0.3.14","uptime_s":139560,"config":{"has_client_id":true,"has_client_secret":true,"callback_url":"https://mcp.plaud.ai/auth/callback","server_url":"https
