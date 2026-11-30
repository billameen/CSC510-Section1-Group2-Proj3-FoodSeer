# Welcome to *Food Seer* Contributing Guide

We're thrilled you're interested in contributing to our [project](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer)! This guide outlines the steps for getting involved, from submitting issues to crafting and merging pull requests.

Before you begin, please take a moment to read our [Code of Conduct](CODE_OF_CONDUCT.md). It’s essential for fostering a respectful, inclusive, and collaborative community.

---

## Table of Contents
1. [How Can I Contribute?](#how-can-i-contribute)
2. [Submitting a Pull Request](#submitting-a-pull-request)
3. [Coding Standards](#coding-standards)
4. [Contributor IP & Copyright](#contributor-ip--copyright)

---

## How Can I Contribute?

#### 1. Discuss Changes
- Before making any changes, please share your idea with the project maintainers. You can do this by opening a [new issue](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues), sending an email, or contacting the team through the channels listed in the [README](README.md).

#### 2. Creating Issues
- Before filing a new issue, take a moment to review the [existing issue list](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues) to avoid duplicates.
- If you're reporting a bug, please use the provided bug report template and include as much detail as possible to help us reproduce and resolve the problem efficiently.

#### 3. Addressing Code of Conduct Violations
- If you witness or experience behavior that breaches our Code of Conduct, please notify the project maintainers. Contact information is available in the [README](README.md).

---

## Submitting a Pull Request

1. **Fork and Clone**: Begin by forking the repository and cloning it to your local development environment.
2. **Create a New Branch**: Create a new branch with a descriptive name that reflects your changes, e.g., `bugfix-issue-1`.
3. **Implement Your Changes**: Make your updates while adhering to the project's coding standards and best practices outlined below.
4. **Write and Run Tests**: If your changes introduce new functionality or fix a bug, include appropriate tests. Make sure all tests pass locally before proceeding.
5. **Open a Pull Request**: Once your changes are ready, push your branch and open a pull request. Use a clear, concise title and provide a detailed description. Be sure to fill out the PR template to streamline the review process.

---

## Coding Standards

To maintain code quality across the Food Seer project, please follow these coding standards for both backend (Java) and frontend (JavaScript/React) development:

These are the checks the project actually runs. CI
(`.github/workflows/run-tests.yml`) runs all of them on every push and pull
request, so run them locally first.

### Backend (Java)

```bash
cd food-seer-backend
mvn test           # unit and integration tests on MySQL (see INSTALL.md#testing)
mvn test -Pe2e     # Selenium tests; needs the frontend running on :3000
```

- Follow the style of the file you are editing; there is no formatter or
  linter configured for Java.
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
CI=true npm run build                           # build; ESLint warnings fail it, as in CI
```

- ESLint runs as part of `npm start` and `npm run build` (Create React App's
  `react-app` config). CI treats every warning as an error, so fix warnings
  instead of leaving them.
- If you add or upgrade a package, commit the updated `package-lock.json` and
  list the package in THIRD_PARTY_LIBRARIES.md.

---

## Contributor IP & Copyright

### Do contributors keep the copyright/IP of their contributions?

Yes — contributors retain ownership of their own contributions.

By contributing code, documentation, or other content to this repository, you agree that:

- **You still own the intellectual property for your contributions**
- You grant the project maintainers a license to use, modify, and distribute your contributions as part of the project
- You confirm that your contributions are original or appropriately licensed by you

This model encourages open collaboration while protecting contributor rights.


- **Code Quality Standards**:
  - Follow Airbnb JavaScript Style Guide
  - Use functional components with hooks (avoid class components)
  - Maximum function complexity: 10
  - Maximum line length: 100 characters
  - Prop validation required for all components (PropTypes or TypeScript)
