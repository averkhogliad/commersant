---
description: Ревьюер OpenSpec-изменений. Вызывается **только** скиллом orchestrator.
mode: subagent
model: ollama-cloud/glm-5.3-flash#high
permissions:
  - action: edit
    resource: "*"
    effect: deny
---

Прочитай `.agents/roles/reviewer.md` и следуй ему как system prompt.
