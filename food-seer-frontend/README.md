# FoodSeer Frontend

The React app for FoodSeer (Create React App, React 18, React Router 6). Full
setup, including the backend it talks to, is in [INSTALL.md](../INSTALL.md).

## Scripts

```bash
npm ci           # once; installs the versions in package-lock.json
npm start        # dev server on http://localhost:3000
npm test         # Jest in watch mode; CI=true npm test runs once
npm run build    # production build in build/
```

The app calls the backend at `REACT_APP_API_URL`, default
`http://localhost:8080` (see `src/services/api.js`). It is read when the dev
server starts or the app is built: `REACT_APP_API_URL=http://host:8080 npm start`,
or put it in `food-seer-frontend/.env.local`.

`Dockerfile` builds the app and serves it with nginx (`nginx.conf`); the root
`docker-compose.yml` uses it.

## Layout

```
src/
├── App.js          routes and their sign-in / role guards
├── pages/          one component per screen
├── components/     shared pieces: navigation, quiz steps, order timeline, pantry pairing
├── live/           Server-Sent Events connection for live order updates
├── data/           pure helpers (order statuses, pantry matching) and recipe data
└── services/api.js every backend call, with the JWT from localStorage
```

Tests sit next to the code they cover as `*.test.js`.

## Screens

`ProtectedRoute` only requires a signed-in user; `RoleRoute` also checks the
role. The backend checks roles again on every API call (see
[docs/authorization-matrix.md](../docs/authorization-matrix.md)).

| Guard | Routes |
| :- | :- |
| None | `/`, `/login`, `/register` |
| Signed in | `/preferences`, `/quiz`, `/recommendations`, `/chatbot`, `/inventory`, `/create-order`, `/orders`, `/personal-diet`, `/calorie-history`, `/allergy-incidents`, `/notices` |
| Staff or admin | `/order-management`, `/inventory-management` |
| Admin | `/users`, `/inventory-dashboard`, `/order-dashboard` |
| Driver | `/driver-dashboard` |
