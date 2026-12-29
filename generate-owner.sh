#!/usr/bin/env bash
# Called inside the temporary build directory. Never accept an address or a Java snippet.
set -eu
owner=${OUTLOOK_OWNER_SHA256:-}
if [[ -n "$owner" && ! "$owner" =~ ^[0-9a-f]{64}$ ]]; then
    echo 'OUTLOOK_OWNER_SHA256 must be a lowercase, 64-digit hex SHA-256 digest.' >&2
    exit 2
fi
workspace=${WORKSPACE_ORIGIN:-}
if [[ -n "$workspace" && ! "$workspace" =~ ^https://[a-z0-9-]+[.][a-z0-9-]+[.]chatgpt[.]site$ ]]; then
    echo 'Use a ChatGPT Sites HTTPS origin without a path, query or fragment.' >&2
    exit 2
fi
printf 'package io.qyh.wxbook;\nfinal class OutlookTarget { static final String DIGEST="%s"; static final String WORKSPACE="%s"; }\n' "$owner" "$workspace"
