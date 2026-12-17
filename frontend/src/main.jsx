import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import Admin from "./Admin.jsx";
import App from "./App.jsx";
import MyGearDrop from "./MyGearDrop.jsx";
import "./styles.css";

const path = location.pathname.replace(/\/$/, "");

createRoot(document.getElementById("root")).render(
  <StrictMode>
    {path === "/admin" ? <Admin /> : path === "/my-gear-drop" ? <MyGearDrop /> : <App />}
  </StrictMode>,
);
