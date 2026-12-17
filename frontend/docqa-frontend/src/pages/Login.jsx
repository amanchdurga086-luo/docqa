
import { useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import {
  FileText,
  Eye,
  EyeOff,
  Mail,
  LockKeyhole,
  ArrowRight,
  ShieldCheck,
} from "lucide-react";

import {
  apiRequest,
  saveAccessToken,
} from "../services/api";

import "../styles/Login.css";

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();

  const [email, setEmail] = useState(
    location.state?.email || ""
  );
  const [password, setPassword] = useState("");

  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const registered = location.state?.registered;

  async function handleSubmit(event) {
    event.preventDefault();

    setError("");

    if (!email.trim() || !password) {
      setError("Please enter your email and password.");
      return;
    }

    try {
      setLoading(true);

      const response = await apiRequest("/api/v1/auth/login", {
        method: "POST",
        body: JSON.stringify({
          email: email.trim(),
          password,
        }),
      });

      if (!response?.accessToken) {
        throw new Error("Invalid login response from server.");
      }

      if (response.tokenType?.toLowerCase() !== "bearer") {
        throw new Error("Unsupported authentication token type.");
      }

      saveAccessToken(response.accessToken);

      // Remove the registration success state.
      navigate("/dashboard", { replace: true });
    } catch (err) {
      setError(
        err.message || "Login failed. Please check your credentials."
      );
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="login-page">
      <section className="login-brand-panel">
        <div className="brand-logo">
          <div className="brand-icon">
            <FileText size={23} />
          </div>
          <span>DocQA</span>
        </div>

        <div className="brand-content">
          <span className="eyebrow">
            YOUR DOCUMENTS. YOUR ANSWERS.
          </span>

          <h1>
            Turn your documents
            <br />
            into <span>knowledge.</span>
          </h1>

          <p>
            Upload your documents, ask questions in natural language,
            and get intelligent answers backed by reliable sources.
          </p>

          <div className="brand-feature">
            <ShieldCheck size={19} />
            <span>Answers grounded in your documents</span>
          </div>
        </div>

        <p className="brand-footer">
          © 2026 DocQA. All rights reserved.
        </p>
      </section>

      <section className="login-form-panel">
        <div className="login-form-container">
          <div className="mobile-brand">
            <div className="brand-icon">
              <FileText size={22} />
            </div>
            <span>DocQA</span>
          </div>

          <div className="form-heading">
            <h2>Welcome back</h2>
            <p>
              Enter your credentials to access your workspace.
            </p>
          </div>

          {registered && (
            <p className="login-success" role="status">
              Account created successfully! Please sign in.
            </p>
          )}

          <form onSubmit={handleSubmit}>
            <div className="form-group">
              <label htmlFor="email">Email address</label>

              <div className="input-wrapper">
                <Mail size={18} />

                <input
                  id="email"
                  type="email"
                  placeholder="you@example.com"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  autoComplete="email"
                  maxLength={255}
                  required
                />
              </div>
            </div>

            <div className="form-group">
              <div className="password-label">
                <label htmlFor="password">Password</label>
              </div>

              <div className="input-wrapper">
                <LockKeyhole size={18} />

                <input
                  id="password"
                  type={showPassword ? "text" : "password"}
                  placeholder="Enter your password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="current-password"
                  minLength={8}
                  maxLength={72}
                  required
                />

                <button
                  type="button"
                  className="password-toggle"
                  onClick={() => setShowPassword(!showPassword)}
                  aria-label={
                    showPassword ? "Hide password" : "Show password"
                  }
                >
                  {showPassword ? (
                    <EyeOff size={18} />
                  ) : (
                    <Eye size={18} />
                  )}
                </button>
              </div>
            </div>

            {error && (
              <p className="form-error" role="alert">
                {error}
              </p>
            )}

            <button
              className="login-button"
              type="submit"
              disabled={loading}
            >
              {loading ? "Signing in..." : "Sign in"}
              {!loading && <ArrowRight size={18} />}
            </button>
          </form>

          <p className="signup-text">
            Don't have an account?{" "}
            <Link to="/register">Create account</Link>
          </p>

          <div className="secure-note">
            <ShieldCheck size={15} />
            <span>Your documents and account are protected.</span>
          </div>
        </div>
      </section>
    </main>
  );
}
