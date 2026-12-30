# The emulator parts dealt by minutes, eight of them (a patch, not applied)

    git apply tasks/patches/emulator-deal-by-minutes.patch

Why: the full run 52718991636 dealt its classes by number. Two of six parts ran out of their 65 minutes and five classes were not
finished or never began, while another part was done in 44. The classes together take about five and a half hours.

`tools/cloud/shard_classes.py` now deals by `tools/cloud/class-minutes.txt`: the longest first, each to the part with the least to do.
The five heavy classes stay last, each in another part. By the table every one of eight parts has about 42 minutes of tests.
A class that is not in the table counts as an average one.

What the patch changes in `avatar-emulator.yml`: eight parts for six, and the table is fetched beside the script, from the same commit.
Without the table the script says so and deals by number. A comment in `tools/cloud-build.ps1` says eight too.

Until the patch is applied the workflow has six parts and does not fetch the table, so it deals by number as before.

It costs two more emulators for each push, each with its own build; the parts end sooner.

When a class grows much longer, or many are new, put the minutes of a later run in the table: the time from its `===` line to its
result line in the job's log.
