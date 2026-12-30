## Claude Code helpers

The lead session (Opus) plans, does the hard parts and reviews. It can hand scoped work to the agents in `.claude/agents/`:
- `coder` (Sonnet): well-defined code changes, fixes and tests, with the files, goal and check spelled out.
- `scout` (Haiku): read-only lookups (find, grep, read logs and docs). Writes no code.

Check every helper's result before using it. A small fix goes back to the same helper; anything beyond it, the lead does itself. Helpers never run on Fable (it can bill usage credits).
