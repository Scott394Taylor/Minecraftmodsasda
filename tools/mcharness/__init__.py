"""Agent harness (ADR 0002): the rules agents delegate under, made checkable.

- ids:      agent ID grammar and parent/child rules (ADR 0001)
- briefs:   brief scaffold and the seven-section check (directive 01, "Delegation brief")
- plan:     swarm plans: sizing, concurrency caps, shared fetch budget
- findings: the structured finding / verdict records workers return, and their aggregation
- ledger:   start and end rows in ops/agent_ledger.csv
Everything here is stdlib only and works offline; it never calls a model or the network.
"""
