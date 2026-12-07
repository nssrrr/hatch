# Code principles

These are my rules for every line of code in Hatch: Java, TypeScript, tests and scripts. They matter to me more than anything else in this project. The goal is simple, readable code that someone new can follow in one pass, and that still scales as the project grows.

After every edit, a hook (`claude-kit/hooks/check-principles.mjs`) checks the mechanical rules. It can't judge readability, so passing the hook doesn't mean the code is good.

## The rules

**No nesting.** Keep code flat. If you're about to put a block inside another block, stop and restructure. Use an early return or `continue`, or move the inner part into its own method.

**No `else`. Ever.** Use early returns, guard clauses and `continue`. No `else if` chains either. Use early returns, a `switch`, or a lookup map. This includes `@else` in Angular templates.

**Don't wrap long lines.** If a line is long, leave it on one line. Don't split arguments, conditions or calls across lines to fit a width. If we use a formatter (Prettier, Spotless), set it up so it never wraps.

**Few interfaces.** Only add an interface when there are two or more real implementations today. No `FooService` + `FooServiceImpl` pairs. A plain class is fine. Spring Data repositories are the obvious exception.

**No long chained calls.** A short stream like `filter` → `map` → `toList` is fine. Past three steps, write a plain loop or split the chain into named variables. Same for RxJS pipes and array chains.

**Scalable, not clever.** Small classes and methods that each do one job. A method should fit on one screen. Clear names over comments. Comments explain *why*, never *what*.

**No over-engineering.** No abstract base classes, factories or generic helpers "for later". Build what we need now in a way that's easy to extend.

**Same words everywhere.** Name things the way the product talks about them (Flow, FlowRun, TriggerRule, Contact, Template). Use the same names in Java, TypeScript, the database and the docs.

**Fail loudly.** Never swallow an exception. Throw with a message that says what went wrong and with which ID.

A short ternary to pick a value is fine. Never nest ternaries. One-line guard clauses without braces are fine: `if (message == null) return;`.

## Java examples

```java
// ❌ Don't
public void handle(IncomingMessage message) {
    if (message != null) {
        if (message.isText()) {
            handleText(message);
        } else {
            handleMedia(message);
        }
    }
}

// ✅ Do
public void handle(IncomingMessage message) {
    if (message == null) return;
    if (message.isText()) {
        handleText(message);
        return;
    }
    handleMedia(message);
}
```

```java
// ✅ continue instead of nesting
for (TriggerRule rule : rules) {
    if (!rule.isActive()) continue;
    if (!rule.matches(message)) continue;
    return Optional.of(rule);
}
return Optional.empty();
```

```java
// ✅ Long line stays on one line
FlowRun run = flowRunRepository.findActiveRun(workspaceId, contactId).orElseThrow(() -> new NotFoundException("No active flow run for contact " + contactId));
```

```java
// ❌ Don't: long chain
List<String> tags = contacts.stream().filter(Contact::isActive).map(Contact::getTags).flatMap(List::stream).filter(tag -> tag.startsWith("vip")).distinct().sorted().toList();

// ✅ Do: a plain loop with named steps
Set<String> vipTags = new TreeSet<>();
for (Contact contact : contacts) {
    if (!contact.isActive()) continue;
    vipTags.addAll(contact.vipTags());
}
```

## TypeScript examples

```ts
// ❌ Don't
if (this.flow()) {
  if (this.flow()!.isPublished) {
    this.showLiveBadge();
  } else {
    this.showDraftBadge();
  }
}

// ✅ Do
const flow = this.flow();
if (!flow) return;
if (flow.isPublished) {
  this.showLiveBadge();
  return;
}
this.showDraftBadge();
```

```html
<!-- ❌ Don't -->
@if (flow.isPublished) { <hatch-live-badge /> } @else { <hatch-draft-badge /> }

<!-- ✅ Do -->
@if (flow.isPublished) { <hatch-live-badge /> }
@if (!flow.isPublished) { <hatch-draft-badge /> }
```

## Spring conventions

- Package by feature, not by layer. For example, `com.hatch.platform.flow` holds `FlowController`, `FlowService`, `FlowRepository`, `Flow` and `FlowDto` together.
- Constructor injection only. No field `@Autowired`.
- Records for DTOs and events.
- Controller → service → repository. Controllers stay thin, with no business logic.
- Mapping is plain code. A static `from(...)` method on the DTO works well. No mapping libraries.
- One global exception handler per service.
- Config in `application.yml`, secrets from environment variables.
- Every query that touches customer data is scoped by workspace through `@TenantId`, never by hand. The one exception is a native query named `...AcrossWorkspaces`, used only where the workspace isn't known yet (decisions.md, 2026-12-05).

## Angular conventions

- Feature folders: `flows/`, `inbox/`, `templates/`, `dashboard/`, and so on.
- Standalone components, signals for state, `inject()` for dependencies.
- One HTTP service per feature. Typed models for every API response.
- Logic lives in the component class or a service, not in the template.

## Tests

- Test behaviour, not implementation details.
- One thing per test, with a name that reads like a sentence: `startsFlowWhenKeywordMatches`.
- Test code follows the same rules: no nesting, no `else`, no wrapped lines.
