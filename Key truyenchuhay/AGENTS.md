# Project Agent Init

## Mandatory Workflow

- Start every task with a short plan before editing, building, or reporting.
- Use subagents for substantive work whenever tools allow it.
- Split work into clear ownership areas so subagents do not overwrite each other.
- Each subagent must do its assigned work independently, then hand off a short result report to main.
- Main agent integrates the handoffs, checks conflicts, verifies the outcome, and reports briefly to the user.
- If subagents/tools are unavailable, state that briefly, then continue with the best local workflow.
- Do not revert user changes unless explicitly requested.

## CodeGraph

- Prefer CodeGraph for structural questions when `codegraph_*` tools are available.
- Use native search/read only for literal text, specific files, or when CodeGraph is unavailable.
