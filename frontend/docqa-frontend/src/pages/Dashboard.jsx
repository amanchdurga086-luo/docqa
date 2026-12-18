import { useCallback, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
  User,
  FileText,
  Upload,
  MessageSquare,
  Plus,
  Search,
  PanelLeftClose,
  PanelLeftOpen,
  LogOut,
  Sparkles,
  Send,
  Bot,
  Copy,
  Check,
  FileUp,
  ShieldCheck,
  Menu,
  X,
  Trash2,
  LoaderCircle,
  AlertCircle,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";

import "../App.css";

import { apiRequest, clearAccessToken } from "../services/api";

function formatFileSize(bytes) {
  if (bytes == null || bytes < 0) return "Unknown size";

  if (bytes < 1024) return `${bytes} B`;

  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KB`;
  }

  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function getStatusDetails(status) {
  switch (status) {
    case "PROCESSING":
      return {
        label: "Processing",
        className: "processing",
        icon: LoaderCircle,
      };

    case "READY":
      return {
        label: "Ready",
        className: "ready",
        icon: CheckCircle2,
      };

    case "FAILED":
      return {
        label: "Failed",
        className: "failed",
        icon: AlertCircle,
      };

    default:
      return {
        label: status || "Unknown",
        className: "unknown",
        icon: AlertCircle,
      };
  }
}

const PAGE_SIZE = 20;

export default function Dashboard() {
  const navigate = useNavigate();
  const fileInputRef = useRef(null);

  const [selectedFile, setSelectedFile] = useState(null);
  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [question, setQuestion] = useState("");
  const [chatMessages, setChatMessages] = useState([]);
  const [asking, setAsking] = useState(false);
  const [chatError, setChatError] = useState("");
  const [copiedMessageId, setCopiedMessageId] = useState(null);
  const [copyErrorMessageId, setCopyErrorMessageId] = useState(null);

  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const [uploadSuccess, setUploadSuccess] = useState("");

  const [documents, setDocuments] = useState([]);
  const [documentsLoading, setDocumentsLoading] = useState(true);
  const [documentsError, setDocumentsError] = useState("");
  const [deletingId, setDeletingId] = useState(null);

  const [currentPage, setCurrentPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [documentSearchOpen, setDocumentSearchOpen] = useState(false);
  const [documentSearch, setDocumentSearch] = useState("");

  const chatEndRef = useRef(null);

  const filteredDocuments = documents.filter((document) =>
    document.originalName
      ?.toLowerCase()
      .includes(documentSearch.trim().toLowerCase()),
  );

  useEffect(() => {
    chatEndRef.current?.scrollIntoView({
      behavior: "smooth",
      block: "end",
    });
  }, [chatMessages, asking]);

  function handleLogout() {
    clearAccessToken();
    navigate("/login", { replace: true });
  }

  function handleFileSelection(event) {
    const file = event.target.files?.[0];

    if (!file) return;

    const isPdf =
      file.type === "application/pdf" ||
      file.name.toLowerCase().endsWith(".pdf");

    if (!isPdf) {
      alert("Please select a PDF file.");
      event.target.value = "";
      return;
    }

    setUploadError("");
    setUploadSuccess("");

    // Store the selected PDF before uploading it to the backend.
    setSelectedFile(file);
  }

  async function handleCopyAnswer(message) {
    try {
      await navigator.clipboard.writeText(message.content);
      setCopiedMessageId(message.id);
      setCopyErrorMessageId(null);

      window.setTimeout(() => {
        setCopiedMessageId((currentId) =>
          currentId === message.id ? null : currentId,
        );
      }, 1800);
    } catch (error) {
      console.error("Failed to copy answer:", error);
      setCopyErrorMessageId(message.id);

      window.setTimeout(() => {
        setCopyErrorMessageId((currentId) =>
          currentId === message.id ? null : currentId,
        );
      }, 1800);
    }
  }

  async function handleQuestionSubmit(event) {
    event.preventDefault();

    const trimmedQuestion = question.trim();

    if (asking || !trimmedQuestion) return;

    // Match backend validation: 3 to 1000 characters.
    if (trimmedQuestion.length < 3 || trimmedQuestion.length > 1000) {
      setChatError("Your question must contain between 3 and 1000 characters.");
      return;
    }

    setAsking(true);
    setChatError("");
    setQuestion("");

    // Display the user's question immediately.
    setChatMessages((previous) => [
      ...previous,
      {
        id: Date.now(),
        role: "user",
        content: trimmedQuestion,
      },
    ]);

    try {
      const response = await apiRequest("/api/v1/questions", {
        method: "POST",
        body: JSON.stringify({
          question: trimmedQuestion,
        }),
      });

      setChatMessages((previous) => [
        ...previous,
        {
          id: Date.now() + 1,
          role: "assistant",
          content: response.answer,
          found: response.found,
          citations: response.citations ?? [],
        },
      ]);
    } catch (error) {
      setChatError(error.message);
      console.error("Question submission failed:", error);
    } finally {
      setAsking(false);
    }
  }

  async function handleUpload() {
    if (!selectedFile || uploading) return;

    setUploading(true);
    setUploadError("");
    setUploadSuccess("");

    try {
      const formData = new FormData();
      formData.append("file", selectedFile);

      const uploadedDocument = await apiRequest("/api/v1/documents", {
        method: "POST",
        body: formData,
      });

      setUploadSuccess(
        `${uploadedDocument.originalName} uploaded successfully.`,
      );

      setSelectedFile(null);
      setCurrentPage(0);

      const response = await apiRequest(
        `/api/v1/documents?page=0&size=${PAGE_SIZE}`,
      );

      setDocuments(response.content ?? []);
      setTotalPages(response.totalPages ?? 0);
      setTotalElements(response.totalElements ?? 0);

      if (fileInputRef.current) {
        fileInputRef.current.value = "";
      }
      // await fetchDocuments(false);
    } catch (error) {
      setUploadError(error.message);
      console.error("Document upload failed:", error);
    } finally {
      setUploading(false);
    }
  }

  const fetchDocuments = useCallback(
    async (showLoader = false) => {
      if (showLoader) {
        setDocumentsLoading(true);
      }

      setDocumentsError("");

      try {
        const response = await apiRequest(
          `/api/v1/documents?page=${currentPage}&size=${PAGE_SIZE}`,
        );

        setDocuments(response.content ?? []);
        setTotalPages(response.totalPages ?? 0);
        setTotalElements(response.totalElements ?? 0);
      } catch (error) {
        setDocumentsError(error.message);
        console.error("Failed to fetch documents:", error);
      } finally {
        setDocumentsLoading(false);
      }
    },
    [currentPage],
  );

  useEffect(() => {
    fetchDocuments(true);
  }, [fetchDocuments]);

  const hasProcessingDocuments = documents.some(
    (document) => document.status === "PROCESSING",
  );

  useEffect(() => {
    if (!hasProcessingDocuments) return;

    const intervalId = setInterval(() => {
      fetchDocuments(false);
    }, 3000);

    return () => clearInterval(intervalId);
  }, [hasProcessingDocuments, fetchDocuments]);

  async function handleDeleteDocument(documentId, documentName) {
    const confirmed = window.confirm(
      `Are you sure you want to delete "${documentName}"?`,
    );

    if (!confirmed) return;

    setDeletingId(documentId);
    setDocumentsError("");

    try {
      await apiRequest(`/api/v1/documents/${documentId}`, {
        method: "DELETE",
      });

      if (documents.length === 1 && currentPage > 0) {
        setCurrentPage((page) => page - 1);
      } else {
        // Refresh the current document page.
        await fetchDocuments(false);
      }
    } catch (error) {
      setDocumentsError(error.message);
      console.error("Document deletion failed:", error);
    } finally {
      setDeletingId(null);
    }
  }

  return (
    <div className="dashboard">
      {/* Mobile overlay */}
      {mobileMenuOpen && (
        <div
          className="mobile-overlay"
          onClick={() => setMobileMenuOpen(false)}
        />
      )}

      {/* Sidebar */}
      <aside
        className={`sidebar ${sidebarOpen ? "" : "sidebar-collapsed"} ${
          mobileMenuOpen ? "sidebar-mobile-open" : ""
        }`}
      >
        <div className="sidebar-header">
          <div className="brand">
            <div className="brand-icon">
              <FileText size={21} />
            </div>

            {sidebarOpen && (
              <span className="brand-name">
                Doc<span>QA</span>
              </span>
            )}
          </div>

          <button
            className="icon-button sidebar-toggle"
            onClick={() => setSidebarOpen(!sidebarOpen)}
            aria-label="Toggle sidebar"
          >
            {sidebarOpen ? (
              <PanelLeftClose size={19} />
            ) : (
              <PanelLeftOpen size={19} />
            )}
          </button>

          <button
            className="icon-button mobile-close"
            onClick={() => setMobileMenuOpen(false)}
            aria-label="Close menu"
          >
            <X size={20} />
          </button>
        </div>

        <div className="sidebar-content">
          <button className="new-chat-button">
            <Plus size={18} />
            {sidebarOpen && <span>New conversation</span>}
          </button>

          <div className="sidebar-section">
            {sidebarOpen && <p className="sidebar-label">WORKSPACE</p>}

            <button className="sidebar-link active">
              <FileText size={18} />
              {sidebarOpen && <span>My Documents</span>}
            </button>

            <button className="sidebar-link">
              <MessageSquare size={18} />
              {sidebarOpen && <span>AI Assistant</span>}
            </button>
          </div>

          {sidebarOpen && (
            <div className="sidebar-tip">
              <div className="tip-icon">
                <ShieldCheck size={18} />
              </div>
              <p>
                Your documents are private and accessible only to your account.
              </p>
            </div>
          )}
        </div>

        <div className="sidebar-footer">
          <div className="user-avatar">A</div>

          {sidebarOpen && (
            <div className="user-info">
              <strong>Your account</strong>
              <span>DocQA workspace</span>
            </div>
          )}

          <button
            className="icon-button logout-button"
            onClick={handleLogout}
            title="Logout"
            aria-label="Logout"
          >
            <LogOut size={18} />
          </button>
        </div>
      </aside>

      {/* Main workspace */}
      <main className="main-workspace">
        <header className="topbar">
          <div className="topbar-left">
            <button
              className="icon-button mobile-menu-button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open menu"
            >
              <Menu size={21} />
            </button>

            <div>
              <h1>Workspace</h1>
              <p>Manage your documents and ask questions.</p>
            </div>
          </div>

          <div className="topbar-right">
            <div className="secure-indicator">
              <ShieldCheck size={15} />
              <span>Secure workspace</span>
            </div>

            <div className="topbar-avatar">A</div>
          </div>
        </header>

        <div className="workspace-content">
          {/* Document panel */}
          <section className="documents-panel">
            <div className="panel-heading">
              <div>
                <h2>My Documents</h2>
                <p>Upload and manage your PDF files</p>
              </div>

              <span className="document-count">
                {totalElements} {totalElements === 1 ? "file" : "files"}
              </span>
            </div>
            <button
              className="upload-area"
              onClick={() => fileInputRef.current?.click()}
            >
              <div className="upload-icon">
                <Upload size={23} />
              </div>

              <strong>Upload a document</strong>
              <span>Click to browse your files</span>
              <small>PDF files only</small>
            </button>
            <input
              ref={fileInputRef}
              type="file"
              accept=".pdf,application/pdf"
              hidden
              onChange={handleFileSelection}
            />
            {selectedFile && (
              <div className="selected-file">
                <FileText size={19} />

                <div className="selected-file-info">
                  <strong>{selectedFile.name}</strong>
                  <span>
                    {(selectedFile.size / (1024 * 1024)).toFixed(2)} MB ·
                    Selected, not uploaded
                  </span>
                </div>

                <button
                  className="icon-button"
                  onClick={() => {
                    setSelectedFile(null);
                    if (fileInputRef.current) {
                      fileInputRef.current.value = "";
                    }
                  }}
                  aria-label="Remove selected file"
                >
                  <X size={17} />
                </button>
              </div>
            )}

            {selectedFile && (
              <button
                className="confirm-upload-button"
                onClick={handleUpload}
                disabled={uploading}
              >
                <Upload size={16} />
                {uploading ? "Uploading..." : "Upload PDF"}
              </button>
            )}
            {uploadError && (
              <div className="upload-feedback upload-error" role="alert">
                {uploadError}
              </div>
            )}
            {uploadSuccess && (
              <div className="upload-feedback upload-success" role="status">
                {uploadSuccess}
              </div>
            )}
            <div className="documents-list-heading">
              <h3>All documents</h3>
              {documentSearchOpen && (
                <input
                  className="documents-search-input"
                  type="search"
                  value={documentSearch}
                  onChange={(event) => setDocumentSearch(event.target.value)}
                  placeholder="Search this page..."
                  aria-label="Search documents on this page"
                  autoFocus
                />
              )}
              <button
                type="button"
                className="icon-button"
                title={documentSearchOpen ? "Close search" : "Search documents on this page"}
                aria-label={documentSearchOpen ? "Close document search" : "Open document search"}
                aria-pressed={documentSearchOpen}
                onClick={() => {
                  setDocumentSearchOpen((open) => {
                    if (open) setDocumentSearch("");
                    return !open;
                  });
                }}
              >
                {documentSearchOpen ? <X size={17} /> : <Search size={17} />}
              </button>
            </div>
            <div className="documents-list">
              {documentsLoading ? (
                <div className="documents-message">
                  <LoaderCircle className="loading-icon" size={23} />
                  <p>Loading documents...</p>
                </div>
              ) : documentsError && documents.length === 0 ? (
                <div className="documents-message documents-error">
                  <AlertCircle size={23} />
                  <p>{documentsError}</p>
                  <button onClick={() => fetchDocuments(true)}>
                    Try again
                  </button>
                </div>
              ) : documents.length === 0 ? (
                <div className="documents-empty">
                  <div className="empty-icon">
                    <FileUp size={25} />
                  </div>

                  <strong>No documents yet</strong>
                  <p>
                    Upload a PDF to start asking questions about your documents.
                  </p>
                </div>
              ) : filteredDocuments.length === 0 ? (
                <div className="documents-message">
                  <Search size={22} />
                  <p>No matching documents on this page.</p>
                </div>
              ) : (
                <div className="document-items">
                  {filteredDocuments.map((document) => {
                    const status = getStatusDetails(document.status);
                    const StatusIcon = status.icon;

                    return (
                      <article className="document-item" key={document.id}>
                        <div className="document-file-icon">
                          <FileText size={19} />
                        </div>

                        <div className="document-item-info">
                          <strong title={document.originalName}>
                            {document.originalName}
                          </strong>

                          <span>
                            {formatFileSize(document.sizeBytes)}
                            {document.pageCount != null
                              ? ` · ${document.pageCount} pages`
                              : ""}
                          </span>

                          <span
                            className={`document-status ${status.className}`}
                          >
                            <StatusIcon size={13} />
                            {status.label}
                          </span>

                          {document.status === "FAILED" &&
                            document.failureReason && (
                              <p className="document-failure">
                                {document.failureReason}
                              </p>
                            )}
                        </div>

                        <button
                          className="icon-button document-delete-button"
                          onClick={() =>
                            handleDeleteDocument(
                              document.id,
                              document.originalName,
                            )
                          }
                          disabled={deletingId === document.id}
                          title="Delete document"
                          aria-label={`Delete ${document.originalName}`}
                        >
                          {deletingId === document.id ? (
                            <LoaderCircle size={16} className="loading-icon" />
                          ) : (
                            <Trash2 size={16} />
                          )}
                        </button>
                      </article>
                    );
                  })}
                </div>
              )}
            </div>
            {documentsError && documents.length > 0 && (
              <div className="upload-feedback upload-error">
                {documentsError}
                <button onClick={() => fetchDocuments(true)}>Retry</button>
              </div>
            )}
            {totalPages > 1 && (
              <div className="document-pagination">
                <button
                  className="icon-button"
                  disabled={currentPage === 0 || documentsLoading}
                  onClick={() => setCurrentPage((page) => page - 1)}
                  aria-label="Previous page"
                >
                  <ChevronLeft size={18} />
                </button>

                <span>
                  Page {currentPage + 1} of {totalPages}
                </span>

                <button
                  className="icon-button"
                  disabled={currentPage >= totalPages - 1 || documentsLoading}
                  onClick={() => setCurrentPage((page) => page + 1)}
                  aria-label="Next page"
                >
                  <ChevronRight size={18} />
                </button>
              </div>
            )}
            <div className="upload-note">
              <ShieldCheck size={15} />
              <span>Your documents stay private to your account.</span>
            </div>
          </section>

          {/* Chat panel */}
          <section className="chat-panel">
            <div className="chat-header">
              <div className="chat-title-icon">
                <Sparkles size={19} />
              </div>

              <div>
                <h2>AI Assistant</h2>
                <p>Ask questions across your documents</p>
              </div>

              <span className="ai-status">
                <span className="status-dot" />
                Ready
              </span>
            </div>
            <div
              className={`chat-body ${
                chatMessages.length > 0 ? "chat-body-active" : ""
              }`}
            >
              {chatMessages.length === 0 ? (
                <div className="welcome-message">
                  <div className="welcome-icon">
                    <Bot size={31} />
                  </div>

                  <h2>Welcome to DocQA</h2>

                  <p>
                    Your AI-powered document assistant. Upload your PDFs and ask
                    questions to find information quickly.
                  </p>

                  <div className="suggestion-card">
                    <Sparkles size={17} />

                    <div>
                      <strong>Get started</strong>
                      <span>
                        Upload a PDF document using the panel on the left. Once
                        processing is complete, ask questions about its
                        contents.
                      </span>
                    </div>
                  </div>
                </div>
              ) : (
                <div className="chat-messages">
                  {chatMessages.map((message) => (
                    <div
                      key={message.id}
                      className={`chat-message ${message.role}`}
                    >
                      <div className="message-avatar">
                        {message.role === "user" ? (
                          <User size={17} />
                        ) : (
                          <Bot size={18} />
                        )}
                      </div>

                      <div className="message-content">
                        <span className="message-author">
                          {message.role === "user" ? "You" : "DocQA Assistant"}
                        </span>

                        <div className="message-bubble">
                          {message.role === "assistant" ? (
                            <div className="markdown-content">
                              <ReactMarkdown remarkPlugins={[remarkGfm]}>
                                {message.content}
                              </ReactMarkdown>
                            </div>
                          ) : (
                            message.content
                          )}
                        </div>

                        {message.role === "assistant" && (
                          <button
                            type="button"
                            className="copy-answer-button"
                            onClick={() => handleCopyAnswer(message)}
                            aria-label={
                              copiedMessageId === message.id
                                ? "Answer copied"
                                : "Copy answer"
                            }
                            title="Copy answer"
                          >
                            {copiedMessageId === message.id ? (
                              <>
                                <Check size={14} />
                                <span>Copied!</span>
                              </>
                            ) : copyErrorMessageId === message.id ? (
                              <span>Copy failed</span>
                            ) : (
                              <>
                                <Copy size={14} />
                                <span>Copy</span>
                              </>
                            )}
                          </button>
                        )}

                        {message.role === "assistant" &&
                          message.found &&
                          message.citations.length > 0 && (
                            <div className="citations-section">
                              <div className="citations-heading">
                                <FileText size={15} />
                                Sources ({message.citations.length})
                              </div>

                              {message.citations.map((citation, index) => (
                                <article
                                  className="citation-card"
                                  key={`${citation.documentId}-${citation.page}-${index}`}
                                >
                                  <div className="citation-header">
                                    <FileText size={15} />

                                    <strong title={citation.filename}>
                                      {citation.filename}
                                    </strong>

                                    <span>Page {citation.page}</span>
                                  </div>

                                  <p>{citation.snippet}</p>
                                </article>
                              ))}
                            </div>
                          )}
                      </div>
                    </div>
                  ))}
                  {asking && (
                    <div className="chat-message assistant">
                      <div className="message-avatar">
                        <Bot size={18} />
                      </div>

                      <div className="message-content">
                        <span className="message-author">DocQA Assistant</span>

                        <div className="typing-indicator">
                          <span />
                          <span />
                          <span />
                          <small>Thinking...</small>
                        </div>
                      </div>
                    </div>
                  )}

                  <div ref={chatEndRef} />
                </div>
              )}
            </div>

            <div className="chat-input-container">
              {chatError && (
                <div className="upload-feedback upload-error" role="alert">
                  {chatError}
                </div>
              )}

              <form className="chat-input-form" onSubmit={handleQuestionSubmit}>
                <textarea
                  value={question}
                  onChange={(event) => {
                    setQuestion(event.target.value);
                    setChatError("");
                  }}
                  placeholder="Ask a question about your documents..."
                  rows={1}
                  maxLength={1000}
                  disabled={asking}
                />

                <button
                  type="submit"
                  className="send-button"
                  disabled={asking || !question.trim()}
                  aria-label="Send question"
                >
                  <Send size={18} />
                </button>
              </form>

              <p className="input-disclaimer">
                <Sparkles size={12} />
                AI responses will be grounded in your uploaded documents.
              </p>
            </div>
          </section>
        </div>
      </main>
    </div>
  );
}
