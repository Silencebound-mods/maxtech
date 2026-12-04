---
navigation:
  title: Tasks
  icon: maxtech_storage:storage_manual
  position: 5
---

# Tasks

A short list of things to try first. A task ticks itself off when you carry its item or earn its advancement; reopen
this page to see your progress.

<GuideTasks />

Pack makers add tasks as data files in `data/<namespace>/maxtech_storage/guide_tasks/`: a `title`, an optional
`text` and `order`, and a `goal` with one of `item`, `tag` or `advancement` (and a `count` for items). Storage's own
tasks are files there too and can be replaced.
