import React from "react";
import ReactDOM from "react-dom/client";
import App from "./App.jsx";
import "./index.css";
import "./assets/scss/theme.scss";
import { BrowserRouter } from "react-router-dom";
import ReactGA from "react-ga4";
import "./utils/http";

ReactGA.initialize("G-0Q7F9F29C5");

ReactGA.send({
  hitType: "pageview",
  page: window.location.pathname,
});

ReactDOM.createRoot(document.getElementById("root")).render(
  <BrowserRouter>
    <App />
  </BrowserRouter>
);
