import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import Admin from "./Admin.jsx";
import App from "./App.jsx";
import "./styles.css";

createRoot(document.getElementById("root")).render(
  <StrictMode>
    {/^\/admin\/?$/.test(location.pathname) ? <Admin /> : <App />}
  </StrictMode>,
);
