---
description: Ревьюер OpenSpec-изменений (pro). Вызывается **только** скиллом orchestrator.
mode: subagent
model: ollama-cloud/minimax-m3#high
permissions:
  - action: edit
    resource: "*"
    effect: deny
---

Прочитай `.agents/roles/reviewer.md` и следуй ему как system prompt.
