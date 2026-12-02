# Welcome to *Food Seer* Contributing Guide

We're thrilled you're interested in contributing to our [project](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer)! This guide outlines the steps for getting involved, from submitting issues to crafting and merging pull requests.

Before you begin, please take a moment to read our [Code of Conduct](CODE_OF_CONDUCT.md). It’s essential for fostering a respectful, inclusive, and collaborative community.

---

## Table of Contents
1. [How Can I Contribute?](#how-can-i-contribute)
2. [Submitting a Pull Request](#submitting-a-pull-request)
3. [Coding Standards](#coding-standards)
4. [Extending Food Seer without breaking it](#extending-food-seer-without-breaking-it)
5. [Contributor IP & Copyright](#contributor-ip--copyright)

---

## How Can I Contribute?

#### 1. Discuss Changes
- Before making any changes, please share your idea with the project maintainers. You can do this by opening a [new issue](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues) or starting a thread in [GitHub Discussions](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/discussions), our chat channel.

#### 2. Creating Issues
- Before filing a new issue, take a moment to review the [existing issue list](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues) to avoid duplicates.
- If you're reporting a bug, please use the provided bug report template and include as much detail as possible to help us reproduce and resolve the problem efficiently.

#### 3. Addressing Code of Conduct Violations
- If you witness or experience behavior that breaches our Code of Conduct, please notify the project maintainers. Contact information is available in the [README](README.md).

---

## Submitting a Pull Request

1. **Fork and Clone**: Begin by forking the repository and cloning it to your local development environment.
2. **Create a New Branch from `development`**: `development` is the working branch; `main` only receives it at release time. Name the branch after what it does, e.g. `fix/issue-31-whey-alias` or `milestone/9-name`, and mention the issue number (`for #31`) in each commit message.
3. **Implement Your Changes**: Make your updates while adhering to the project's coding standards and best practices outlined below.
4. **Write and Run Tests**: If your changes introduce new functionality or fix a bug, include appropriate tests. Make sure all tests pass locally before proceeding.
5. **Open a Pull Request into `development`**: Once your changes are ready, push your branch and open a pull request against `development`. Use a clear, concise title and say what changed and how you tested it. It needs one approval from another team member and green CI before it is merged; delete the branch afterwards.

---

## Coding Standards

To maintain code quality across the Food Seer project, please follow these coding standards for both backend (Java) and frontend (JavaScript/React) development:

These are the checks the project actually runs. CI runs all of them on
every push and pull request (`.github/workflows/`: Build & Test, Style,
Format, Lint, Mutation Tests and the three evals), so run them locally first.

### Backend (Java)

```bash
cd food-seer-backend
mvn test               # unit and integration tests on MySQL (see INSTALL.md#testing)
mvn test -Pe2e         # Selenium tests; needs the frontend running on :3000
mvn checkstyle:check   # style checker (rules in config/checkstyle.xml)
mvn spotless:apply     # formatter: unused imports, tabs, trailing whitespace
mvn test-compile org.pitest:pitest-maven:mutationCoverage   # mutation tests (CI fails below 90%)
```

- Checkstyle and Spotless must pass. If one method really needs an
  exception (a long seed-data method, say), annotate it with
  `@SuppressWarnings("checkstyle:RuleName")` and a comment saying why,
  rather than loosening the rule for everyone.
- Follow Java naming conventions (camelCase for methods and variables,
  PascalCase for classes) and use meaningful names.
- Give public classes and methods a Javadoc comment that says what they do
  and why.
- Change the database schema only through a new Flyway migration in
  `src/main/resources/db/migration` (see INSTALL.md#database-migrations);
  never edit a merged one.

### Frontend (JavaScript/React)

```bash
cd food-seer-frontend
npm ci                                          # install the locked versions
npm test -- --watchAll=false                    # Jest
npm run lint                                    # ESLint (syntax checker, .eslintrc.json)
npm run format                                  # Prettier (formatter, .prettierrc.json)
CI=true npm run build                           # build; ESLint warnings fail it, as in CI
```

- ESLint (`eslint:recommended` plus Create React App's rules) and Prettier
  must pass. CI treats every ESLint warning as an error, so fix warnings
  instead of leaving them.
- If you add or upgrade a package, commit the updated `package-lock.json` and
  list the package in THIRD_PARTY_LIBRARIES.md.

---

## Extending Food Seer without breaking it

Food Seer's riskiest promises (no customer sees a dish they're allergic to,
no role reaches an endpoint it shouldn't, no order skips a state) each have
one place in the code and one test that guards it. If your change touches
one of these areas, go through that place, not around it:

| If you... | Do this | What fails if you don't |
| :- | :- | :- |
| Add or change an API endpoint | Add its row (method, path, which roles may call it) to the table in `AuthorizationMatrixTest` and to [docs/authorization-matrix.md](docs/authorization-matrix.md) | `AuthorizationMatrixTest.matrixCoversEveryEndpointAndEachHasARoleRule` fails for any endpoint without a row or a role rule |
| Show a list of dishes to a customer | Get it from the server through `MenuSafety` (for example `GET /api/foods/safe`). Never filter allergies in the browser | `MenuSafetyTest`, `SafeMenuAgreesWithChatTest`, and the **Safe Menu Eval** workflow (0 unsafe dishes allowed) |
| Change how allergens are matched | Change `AllergenMatcher`, which trace-back, the safe menu and the assistant all share | **M0 Eval** and **Safe Menu Eval**; don't add aliases just to make held-out phrasings pass |
| Change what the AI Assistant can suggest | Keep every suggestion going through `ChatSafetyFilter` | **Chat Safety Eval** (0 unsafe suggestions allowed) |
| Add an order status or move | Add it to the transition table in `OrderStatus` and go through `OrderStateMachine` | `OrderStateMachineTest`, and PITest on the order classes |
| Change the database schema | Add a new Flyway migration (`V8__...sql`) in `src/main/resources/db/migration`. Never edit a merged one | Hibernate's schema validation fails at startup and in CI |
| Add a package | Commit the lock file and list it in [THIRD_PARTY_LIBRARIES.md](THIRD_PARTY_LIBRARIES.md) | `npm ci` in CI |

If an eval fails, don't tune the eval to pass. Do a spiral review the way
[docs/m0-runs/](docs/m0-runs/) and [docs/safe-menu-eval-runs/](docs/safe-menu-eval-runs/) did,
and record each run.

---

## Contributor IP & Copyright

### Do contributors keep the copyright/IP of their contributions?

Yes — contributors retain ownership of their own contributions.

By contributing code, documentation, or other content to this repository, you agree that:

- **You still own the intellectual property for your contributions**
- You grant the project maintainers a license to use, modify, and distribute your contributions as part of the project
- You confirm that your contributions are original or appropriately licensed by you

This model encourages open collaboration while protecting contributor rights.
