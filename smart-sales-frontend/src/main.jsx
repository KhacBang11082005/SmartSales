import { StrictMode } from "react";
import { createRoot } from "react-dom/client";

import "./index.css";
import "./styles/motion.css";
import "./styles/product-card.css";
import "./styles/empty-state.css";

import App from "./App.jsx";

import { CartProvider } from "./context/CartContext";
import { AuthProvider } from "./context/AuthContext";


createRoot(document.getElementById("root")).render(

    <StrictMode>

        <AuthProvider>

            <CartProvider>

                <App />

            </CartProvider>

        </AuthProvider>

    </StrictMode>

);