
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  FileText,
  Mail,
  LockKeyhole,
  Eye,
  EyeOff,
  ArrowRight,
  ShieldCheck,
} from "lucide-react";
import { apiRequest } from "../services/api";
import "../styles/Register.css";

export default function Register() {
  const navigate = useNavigate();

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");

  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);

  const [acceptedTerms, setAcceptedTerms] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  async function handleSubmit(event) {
    event.preventDefault();

    setError("");
    setSuccess("");

    if (!email.trim() || !password || !confirmPassword) {
      setError("Please fill in all fields.");
      return;
    }


    if (password.length < 8) {
      setError("Password must contain at least 8 characters.");
      return;
    }

    if (password !== confirmPassword) {
      setError("Passwords do not match.");
      return;
    }

    if (!acceptedTerms) {
      setError("Please accept the terms and conditions.");
      return;
    }

    try {
      setLoading(true);

      await apiRequest("/api/v1/auth/register", {
        method: "POST",
        body: JSON.stringify({
          email: email.trim(),
          password,
        }),
      });

      setSuccess("Account created successfully! Redirecting to login...");

      setTimeout(() => {
        navigate("/login", {
          state: { registered: true, email: email.trim() },
        });
      }, 1200);
    } catch (err) {
      setError(err.message || "Registration failed. Please try again.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="register-page">
      <section className="register-brand-panel">
        <div className="brand-logo">
          <div className="brand-icon">
            <FileText size={23} />
          </div>
          <span>DocQA</span>
        </div>

        <div className="register-brand-content">
          <span className="eyebrow">SMARTER DOCUMENT MANAGEMENT</span>

          <h1>
            Your knowledge,
            <br />
            <span>one question away.</span>
          </h1>

          <p>
            Create your account and transform the way you
            interact with your documents using AI-powered
            question answering.
          </p>

          <div className="register-benefits">
            <div>
              <ShieldCheck size={19} />
              <span>Secure document storage</span>
            </div>

            <div>
              <FileText size={19} />
              <span>AI-powered document search</span>
            </div>
          </div>
        </div>

        <p className="brand-footer">
          © 2026 DocQA. All rights reserved.
        </p>
      </section>

      <section className="register-form-panel">
        <div className="register-form-container">
          <div className="mobile-brand">
            <div className="brand-icon">
              <FileText size={22} />
            </div>
            <span>DocQA</span>
          </div>

          <div className="register-heading">
            <h2>Create your account</h2>
            <p>Get started with your personal DocQA workspace.</p>
          </div>

          <form onSubmit={handleSubmit}>
            <div className="register-group">
              <label htmlFor="register-email">Email address</label>

              <div className="register-input">
                <Mail size={18} />

                <input
                  id="register-email"
                  type="email"
                  placeholder="you@example.com"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  autoComplete="email"
                  required
                />
              </div>
            </div>

            <div className="register-group">
              <label htmlFor="register-password">Password</label>

              <div className="register-input">
                <LockKeyhole size={18} />

                <input
                  id="register-password"
                  type={showPassword ? "text" : "password"}
                  placeholder="Create a password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="new-password"
                  minLength={8}
                  required
                />

                <button
                  type="button"
                  className="register-password-toggle"
                  onClick={() => setShowPassword(!showPassword)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                >
                  {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
                </button>
              </div>

              <span className="password-hint">
                Use at least 8 characters.
              </span>
            </div>

            <div className="register-group">
              <label htmlFor="confirm-password">Confirm password</label>

              <div className="register-input">
                <LockKeyhole size={18} />

                <input
                  id="confirm-password"
                  type={showConfirmPassword ? "text" : "password"}
                  placeholder="Confirm your password"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  autoComplete="new-password"
                  minLength={8}
                  required
                />

                <button
                  type="button"
                  className="register-password-toggle"
                  onClick={() =>
                    setShowConfirmPassword(!showConfirmPassword)
                  }
                  aria-label={
                    showConfirmPassword ? "Hide password" : "Show password"
                  }
                >
                  {showConfirmPassword ? (
                    <EyeOff size={18} />
                  ) : (
                    <Eye size={18} />
                  )}
                </button>
              </div>
            </div>

            <label className="register-terms">
              <input
                type="checkbox"
                checked={acceptedTerms}
                onChange={(e) => setAcceptedTerms(e.target.checked)}
              />

              <span>
                I agree to the terms and conditions and privacy policy.
              </span>
            </label>

            {error && (
              <p className="register-error" role="alert">
                {error}
              </p>
            )}

            {success && (
              <p className="register-success" role="status">
                {success}
              </p>
            )}

            <button
              className="register-button"
              type="submit"
              disabled={loading}
            >
              {loading ? "Creating account..." : "Create account"}
              {!loading && <ArrowRight size={18} />}
            </button>
          </form>

          <p className="register-login-link">
            Already have an account?{" "}
            <Link to="/login">Sign in</Link>
          </p>

          <div className="register-secure-note">
            <ShieldCheck size={15} />
            <span>Your account is protected and secure.</span>
          </div>
        </div>
      </section>
    </main>
  );
}
