import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import Admin from "./Admin.jsx";
import App from "./App.jsx";
import AuthPopup from "./AuthPopup.jsx";
import { isAuthPopup, supabase } from "./lib/auth.js";
import MyGearDrop from "./MyGearDrop.jsx";
import Privacy from "./Privacy.jsx";
import "./styles.css";

const path = location.pathname.replace(/\/$/, "");

createRoot(document.getElementById("root")).render(
  <StrictMode>
    {supabase && isAuthPopup() ? <AuthPopup /> : path === "/admin" ? <Admin /> : path === "/my-gear-drop" ? <MyGearDrop /> : path === "/privacy" ? <Privacy /> : <App />}
  </StrictMode>,
);
