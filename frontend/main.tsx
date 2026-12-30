import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import "./style.css";
createRoot(document.getElementById("root")!).render(
  import.meta.env.VITE_PREVIEW === "true" ? (
    <section style={{maxWidth: 980, margin: "5vh auto", padding: "0 24px", fontFamily: "system-ui"}}>
      <strong style={{color:"#a33912", fontSize:24}}>Foodio</strong>
      <h2 style={{fontSize:"clamp(24px,4vw,42px)", margin:"24px 0 8px"}}>From menu to doorstep</h2>
      <p style={{marginBottom:24}}>Watch an order move from the customer’s cart to the kitchen and out for delivery.</p>
      <video style={{width:"100%",borderRadius:16}} controls muted playsInline autoPlay src="/walkthrough.mp4" />
      <p style={{marginTop:16}}>Recorded demo · <a style={{textDecoration:"underline"}} href="https://github.com/Kartikey027/Foodio">Source and local setup</a></p>
    </section>
  ) : <BrowserRouter>
    <App />
  </BrowserRouter>,
);
