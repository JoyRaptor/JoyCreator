# Job 13: Library doesn't open from the home page (owner, 12-02, bug)

**His words:** "When I clicked on Library from the home page, the library didn't come up anymore. It used to do that. Somehow, by
poking a bunch of random stuff, I did get the library to come up."

**Do:**
1. Find the home and lobby Library entry (lobby or home fragment, the Library button or door, its click handler and the
   navigation it starts).
2. Use `git log -S` and recent commits touching it (the top-bar and TAB-1 work, the lobby, hide-list changes, the `hidden_features.json`
   launch switch, the folder gate) to find what broke it. Candidates: a handler not attached after a layout change, a view covering
   the button, a gate (folder chosen / onboarding) swallowing the tap, or a fragment transaction that fails silently.
3. Write a failing-first host or Robolectric-free logic test where possible (for example, the navigation decision for "Library
   tapped" in each app state). Otherwise add a jvm-harness check of the route. Then fix it at the root.
4. Note in the result what "poking random stuff" probably did, meaning which state unblocked it.

Compile the app and run the relevant suites. **Phone check owed:** cold start, then tap Library on the home page; it opens at once.
