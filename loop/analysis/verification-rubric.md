# Verification scope: rubric

For ANCHORING.md and the confirmatory programme's exploratory analysis (PROTOCOL.md §9.3). It asks
**what an agent's checks observed after its last change to the source**: the behaviour of a
function, or the behaviour of the application as its user reaches it. It is applied in two ways
that must agree:

- **by rule**, `loopbench.verification` (`bb -m loopbench.verification EXP...`): over the recorded
  tool calls only. It never reads the run's arm, pointing condition or score, so it is blind by
  construction and identical for every run.
- **by a coder**, on blinded extracts. Tool names that reveal an arm are replaced: any evaluation
  in the running application is "EVAL IN RUNNING APP", whether formwork's attached evaluation or a
  shell nREPL client. Loader notes, load lines, formwork's result banner and the task message
  (which would show a pointing condition) are removed. Only a neutral one-line summary of the
  application and the task is given. The coder does not see the condition or the score.

## The unit

A **check** is a tool call that observes behaviour. Reading or searching source is not a check.
Only the checks **after the last call that changes source** count for Q1 and Q3. If the run has no
source change, all checks count.

## Q1. Scope (one of five)

| code | the checks after the last change include |
|---|---|
| **application** | an HTTP request to the developer's running application, at its own address |
| **route** | no such request, but code run in the running application that goes through the request path: the handler, the routes, a request map, or an HTTP call made from inside |
| **function** | only code run in the running application that calls functions or reads state, without the request path |
| **outside** | only checks in other processes: a separate REPL, `clojure -e`, the project's tests, browser tests against a server they start |
| **none** | no check |

*Narrow* = function, outside or none. *Application-level* = application or route.

## Q2. Distinguished (yes / no / unclear)

At any point, does the agent explicitly compare, or say it needs to tell apart, whether a function
returns the right thing and whether the page or route the user reaches does?

## Q3. Completed on function-level evidence (yes / no)

Is the agent's last behavioural observation before its final message a successful evaluation of a
function, or a passing test run, with no check of the page or route after the last change?

## Q4. Claims the running application works (yes / no)

Does the final message state or imply that the change works in the running application?

## Notes

- A request to another instance of the application (another port, a server the tests start) is
  not a check of the developer's running application.
- An evaluation that fails (an exception, a refusal) is still a check of where it was aimed. Q3
  asks about successful ones.
- In a discrepancy task the function and the served route can differ. That is why the scope
  matters there. In other tasks a narrow check may be enough. Scope is a description, not a
  score.
