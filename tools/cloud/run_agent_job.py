"""Run one queued job (tasks/cloud-jobs/<job>.md) with the Claude Agent SDK on a GitHub runner.

The owner's API credit covers the Agent SDK (not the Claude Code product), so jobs run through the SDK.
Usage: python tools/cloud/run_agent_job.py <job> <model> <max_turns> <branch>
"""
import asyncio
import json
import os
import sys

from claude_agent_sdk import ClaudeAgentOptions, query


async def main() -> int:
    job, model, max_turns, branch = sys.argv[1:5]
    prompt = (
        "You are working on Joy Creator on a GitHub runner (Linux, no phone, no emulator in this job).\n"
        f"Read `tasks/cloud-jobs/README.md`, then do the job in `tasks/cloud-jobs/{job}.md`.\n"
        f"You are on branch `{branch}`. Commit as you go with plain git. Do not push and do not touch other branches; "
        "the workflow pushes your branch when you finish.\n"
        f"End by writing `tasks/cloud-jobs/results/{job}.md`.\n"
        f"Your queue position is {os.environ.get('JOB_POSITION', '')}; ten jobs run side by side, so pick work as your brief says for parallel workers.\n"
        "Finish the WHOLE job, not a first slice: keep going until it is complete, tested and written up, using the turns you have."
    )
    options = ClaudeAgentOptions(
        model=model,
        max_turns=int(max_turns),
        allowed_tools=["Bash", "Read", "Write", "Edit", "Glob", "Grep"],
        permission_mode="bypassPermissions",  # a throwaway runner with no secrets beyond the job's own
        system_prompt={"type": "preset", "preset": "claude_code"},
        setting_sources=["project"],
    )
    failed = False
    async for message in query(prompt=prompt, options=options):
        kind = type(message).__name__
        if kind == "ResultMessage":
            info = {k: getattr(message, k, None) for k in ("subtype", "is_error", "num_turns", "total_cost_usd", "duration_ms")}
            print("RESULT " + json.dumps(info), flush=True)
            print(getattr(message, "result", "") or "", flush=True)
            failed = bool(getattr(message, "is_error", False))
        elif kind == "AssistantMessage":
            for block in getattr(message, "content", []) or []:
                text = getattr(block, "text", None)
                if text:
                    print(text, flush=True)
                elif getattr(block, "name", None):
                    print(f"[tool] {block.name}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
