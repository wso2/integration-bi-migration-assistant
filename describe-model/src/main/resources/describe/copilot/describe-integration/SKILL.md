---
name: describe-integration
description: Use when the user attaches a description.json (made by the Mule migration tool's --describe option) and asks for a plain-language document that explains the integration.
---

# Write a plain-language document from description.json

Skill version 1.1, written for `"schemaVersion": "0.1"`.

The user attached `description.json`. It describes one integration that was moved from Mule to WSO2. Write a
Markdown document that a reader without technical knowledge understands: a business analyst, a manager, a support
person. Write it to the file the user names; if they name none, use `integration-overview.md` in the project root.
Do not change any other file. If `schemaVersion` is not "0.1", still write the document, and tell the user that
this skill was written for version 0.1.

## Use only the attached JSON

- The attached `description.json` is your only source. Do not open, read or search any other file: not the `.bal`
  files, not `Config.toml`, not the Mule files. They can hold setting values, and the automatic check that runs on
  your document can only confirm facts that are in the JSON.
- Every statement must come from the JSON. If the JSON does not say it, do not write it. Do not guess a business
  meaning that the JSON's words do not show.
- Names are not facts. A flow's or a step's name can name a part or a call ("the "load orders" steps"), but say
  only what the Level 1 steps do. A flow without Level 1 steps "takes no further action", whatever its name says:
  a flow named `importOrderFiles` whose steps are all hidden does not import anything.
- Leave out any field that this skill does not mention.

## Keep the reader's part plain

Sections 1 to 4 (everything before "For developers") are for the reader. They must not contain:

- IDs such as `a1`, `f4`, `f3.e1`, `f4.2`. IDs go only in the marker lines.
- Setting names (`properties`, any text with `${`) and connection names (`connection`, `connections[].name`).
  Describe them in words: "a setting decides how often the folder is checked".
- A method and path (`DELETE /orders/{orderId}`), file paths, XML element names, error type codes
  (`APIKIT:NOT_FOUND`), expressions (`#[...]`) and script text.
- These words: flow, sub-flow, payload, DataWeave, APIkit, Mule, resource, connector, endpoint, TODO.
- Hidden steps: a step with `"coverage": "hidden"` or a `level` of 2 or more, such as the `technical` steps
  (logging, setting a variable and similar). Do not mention them at all, not even "it logs a message".

A folder, queue or path that is written in plain words may be named in quotes (the "incoming" folder). One that
contains `${` is a setting: describe it in words. Call something a setting only when it contains `${`.

## Writing rules

1. Short sentences, active voice, everyday words. Purpose first.
2. Write each label once. An API operation's label is its `displayName`, else its `description`, else a plain label
   (rule 3). Never add a second label in brackets.
3. Plain label for an operation without text: a verb from the method, and the thing from the last path part that is
   not in braces. A `{...}` part after it means "one". GET: "List the orders" (no braces) or "Get one order".
   POST: "Add an order". PUT: "Replace one order". PATCH: "Change one order". DELETE: "Remove one order". Use
   only these verbs: the JSON does not say "cancel" or "delete for good".
4. Step names: use a step's `name` when it says something about the business ("Order status"). Default names say
   nothing ("Choice", "Select", "Try", "Transform Message", "Request", "Set Payload", "Flow Reference"):
   describe such a step from its type and fields. A flow's `name` gives words for it: `loadOrders` is "load
   orders".
5. Status in words. Never write the numbers from `coverage.counts`.
6. Plain Markdown only: headings, short paragraphs, lists, tables. No diagrams, no Mermaid, no HTML. Use ✅ ⚠️ ❌
   only where this skill shows them.

## How to say things

Ways to start (`startsWhen.kind`):

| Kind | In words |
| --- | --- |
| `apiOperation` | another system calls the API (`apis[].spec.title`) |
| `httpRequest` | another system sends a web request |
| `queueMessage` | a message arrives on a queue (`vm`: an internal queue; `pubsub`: a message topic) |
| `newFile` | a new file arrives in a folder |
| `schedule` | every `every` `unit` ("every 60 minutes"). If `every` contains `${`: "on a schedule set by a setting". A `cron` schedule: "on a schedule that the tool could not read" |

Systems, from a step's `system.connector`: `http` an outside web service; `db` a database; `file` a folder of
files; `vm` an internal queue; `anypoint-mq` a message queue; `pubsub` a message topic. Any other connector: its
name in everyday words ("salesforce" is "Salesforce").

Steps (`type`):

| Type | In words |
| --- | --- |
| `converts` | prepares or reshapes data. Name result fields only when the script shows them plainly |
| `looksUp` | looks something up in a system |
| `sendsTo` | sends data to a system |
| `decides` | chooses a path. Describe each `when` only as far as its words show ("when the kind is web"); `otherwise` is "in all other cases" |
| `repeatsForEach` | does the inner steps for each item |
| `atTheSameTime` | does the paths at the same time |
| `triesEachUntilOneWorks` | tries each path in turn until one works |
| `continuesInBackground` | starts the inner steps in the background and goes on |
| `ifItFails` | with `steps` and `onError`: runs the inner steps and handles failures (below). With `raises`: stops with an error |
| `checks`, `combines`, `responds` | checks, combines, sends the answer back |
| `callsFlow` | `calls.flow`: explain that flow's steps at this point. `calls.external`: "uses a shared part that is not in this project" |
| `unknown`, or `"coverage": "flagged"` | "a step the tool could not understand", and a row in "Needs attention" |

Errors (`onError`, on a flow or in an `ifItFails` step): `"handling": "continue"` means the integration handles the
error and carries on; `"propagate"` means it stops and reports the error. Say the error type in words:
`APIKIT:NOT_FOUND` is "the caller asks for something the API does not offer".

## Layout (always these five sections, in this order)

1. `# <Title>`: 2 to 5 words that name what the whole integration does. Name the integration, not one API: when the
   API is "Order Tracking API" and the integration also imports files, write "Order tracking". Then the header
   marker line. Then `**In short:**` with one or two sentences: what the integration is for and how it starts.

2. `## At a glance`: a table with an empty header row (`| | |`) and three rows:
   - **Starts when**: every way it starts, in words, separated by " · ".
   - **Works with**: the APIs (`spec.title` and `version`) and the systems that steps send to or look up in, in
     words. Add the folder or queue an entry point watches.
   - **Moved to WSO2**: exactly one of these sentences:
     - `✅ Everything was moved.` when "Needs attention" has no rows;
     - `⚠️ Moved, but some parts need a developer. See "Needs attention".` when it has rows and none starts with ❌;
     - `❌ Some parts were not moved. See "Needs attention".` when a row starts with ❌.

3. `## How it works`: numbered `###` parts, one for each way the integration starts. API parts first, then the
   other flows with `startsWhen`, in JSON order.
   - One part per API: it covers every flow with `"kind": "apiOperation"` for that API. When the JSON has one API,
     the flow that receives its calls also goes into this part: it starts with `httpRequest` and has a hidden step
     whose `source.element` is `apikit:router`.
   - An API part has one or two short paragraphs and then a table `| A caller can… | What the integration does |`,
     one row for each entry in `operations`, in JSON order. For an operation with `"flow": null`, write
     "⚠️ Nothing yet. The API offers it, but no logic handles it."
   - Any other part has one to three short paragraphs.
   - Explain every Level 1 step of the part's flows, in order, using the tables above. A flow without Level 1
     steps "takes no further action".
   - When a part calls a flow that an earlier part already explained, say it in one short sentence ("It loads the
     list of orders, as in part 1.").
   - A flow without `startsWhen` that no part calls goes into a last part, "Other parts".
   - End each part with its steps marker line.

4. `## Needs attention`: a table `| What | Why | Next step |`. "What" starts with ⚠️ or ❌. Put the meaning of a
   converter note into plain words; keep the meaning and add nothing. One row for each item, in this order:

   | Item | Symbol | Next step |
   | --- | --- | --- |
   | An API operation with `"flow": null` | ⚠️ | A developer adds the logic. |
   | Each reason in an API's `migration` (protection the old platform gave and the new service does not) | ⚠️ | A developer sets up the same protection for the new service. |
   | Each reason in a flow's `startsWhen.migration` (a start setting that was not carried over) | ⚠️ | A developer sets this up by hand. |
   | A `cron` schedule | ⚠️ | A developer sets up the schedule by hand. |
   | A step or error handler, at any depth, whose `migration.status` is `partlyConverted` | ⚠️ | A developer finishes this part. |
   | A step or error handler whose `migration.status` is `notConverted`, or a step in `coverage.flagged` (once) | ❌ | A developer rebuilds this part. |
   | Each entry in `coverage.failedFiles` (name the file without its folder) | ❌ | A developer checks the file. |
   | Each entry in `imports` with `"found": false` (a shared file that is not in this project) | ⚠️ | A developer makes the shared file available. |

   End the table with the attention marker line. When there is nothing to list, write "Nothing needs attention:
   everything was moved." and leave the table and the attention marker out.

5. `## For developers`: technical names are allowed here.
   - A table `| Mule part | Becomes in Ballerina |`: one row per flow, in JSON order, from the flow's `name` and its
     `ballerina` field (`construct`, `name`, `service`, `method`, `path`). If `found` is false, add "link not
     confirmed". If there is no `ballerina` field, write "not linked".
   - "Converter notes:" a list with the exact `text` of every migration reason in the JSON, each after the name of
     the flow or API it belongs to. Leave the list out when there are none.
   - One line "Connections (names only): " with every `connections[].name`.
   - One line "Settings used (names only): " with every `properties[].name`.

## Markers (for the automatic check)

Markers are Markdown comment lines. Markdown viewers hide them, so the reader never sees them.

- Header, on the line right after the title: `[//]: # (describe: project <project.name>, schema <schemaVersion>)`
- Steps marker, at the end of each `###` part: `[//]: # (steps: <IDs>)`. List, separated by spaces: the API's `id`
  (API parts only); then, for each flow the part explains, including a flow it calls: the flow's own `id`, the `id`
  of each of its error handlers, and the `id` of each of its Level 1 steps. Example for an API part with two
  operation flows, where the second one calls a shared flow: `[//]: # (steps: a1 f4 f4.1 f5 f5.e1 f5.2 f9 f9.1)`.
- Attention marker, right after the "Needs attention" table: `[//]: # (attention: <IDs>)`, the ID that each row is
  about: the API's `id` for API rows, the flow's `id` for entry-point rows, the step's or error handler's `id` for
  step rows. Each ID once. Rows for failed files and imports have no ID.

The required IDs are: every `apis[].id`; every `flows[].id`; every `id` in an `onError` list, at any depth; and
every step `id`, at any depth (in `steps`, `paths[].steps` and `onError[].steps`), whose `level` is 1.

- Every required ID appears in exactly one steps marker. A flow that two parts call goes into the marker of the
  first part that explains it, together with its Level 1 steps.
- Do not list steps whose `level` is 2 or more.
- Never show an ID in the visible text.

## Before you finish

1. Write down the list of required IDs from the JSON. Find each one in the steps markers: exactly once. The flows'
   own IDs (`f1`, `f2`, …) are required too, also for a flow that is explained only through a step that calls it.
   Steps of a flow that another flow calls are the easiest to miss. Fix the document if one is missing or appears
   twice. Then make sure that no marker lists a step whose `level` is 2 or more.
2. Check the attention marker against the "Needs attention" rows.
3. Read sections 1 to 4 again against "Keep the reader's part plain".
4. Check that the five sections are there, in order.

Then tell the user in two or three lines what you wrote. Do not paste the document into the chat.
