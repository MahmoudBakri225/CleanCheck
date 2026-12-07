package com.cleancheck.application;

/** OpenAPI 3.0.3 specification document for the local CleanCheck REST API. */
final class OpenApiSpec {

    private OpenApiSpec() {
    }

    static String json() {
        return SPEC;
    }

    private static final String SPEC = """
            {
              "openapi": "3.0.3",
              "info": {
                "title": "CleanCheck Local REST API",
                "version": "1.0.0",
                "description": "Offline-first Java static analysis, quality scoring, OWASP security review, SQLite scan history, baseline tracking, and scan comparison API (loopback-only)."
              },
              "servers": [
                {
                  "url": "http://127.0.0.1:8080",
                  "description": "Local CleanCheck Web Server"
                }
              ],
              "components": {
                "securitySchemes": {
                  "BearerAuth": {
                    "type": "http",
                    "scheme": "bearer",
                    "description": "15-minute opaque token returned by POST /api/v1/auth/login"
                  }
                }
              },
              "security": [
                {
                  "BearerAuth": []
                }
              ],
              "paths": {
                "/api/v1/health": {
                  "get": {
                    "summary": "Health check",
                    "security": [],
                    "responses": {
                      "200": { "description": "Server is UP" },
                      "405": { "description": "Method not allowed" }
                    }
                  }
                },
                "/api/v1/openapi.json": {
                  "get": {
                    "summary": "Download OpenAPI 3.0.3 specification",
                    "security": [],
                    "responses": {
                      "200": { "description": "OpenAPI JSON document" },
                      "405": { "description": "Method not allowed" }
                    }
                  }
                },
                "/api/v1/auth/login": {
                  "post": {
                    "summary": "Authenticate and issue Bearer token",
                    "security": [],
                    "requestBody": {
                      "required": true,
                      "content": {
                        "application/json": {
                          "schema": {
                            "type": "object",
                            "required": ["username", "password"],
                            "properties": {
                              "username": { "type": "string" },
                              "password": { "type": "string", "minLength": 12 }
                            }
                          }
                        }
                      }
                    },
                    "responses": {
                      "200": { "description": "Bearer token issued (expiresIn: 900)" },
                      "400": { "description": "Missing username or password strings" },
                      "401": { "description": "Invalid credentials" },
                      "413": { "description": "Body too large" },
                      "415": { "description": "Content-Type must be application/json" },
                      "503": { "description": "API auth env vars/properties not configured" }
                    }
                  }
                },
                "/api/v1/auth/me": {
                  "get": {
                    "summary": "Inspect current authenticated principal",
                    "responses": {
                      "200": { "description": "Username and token expiration" },
                      "401": { "description": "Missing, invalid, or expired token" }
                    }
                  }
                },
                "/api/v1/auth/logout": {
                  "post": {
                    "summary": "Revoke current Bearer token",
                    "responses": {
                      "204": { "description": "Token revoked" },
                      "401": { "description": "Missing, invalid, or expired token" }
                    }
                  }
                },
                "/api/v1/scan": {
                  "get": {
                    "summary": "Run read-only static analysis",
                    "parameters": [
                      { "name": "project", "in": "query", "required": false, "schema": { "type": "string" } }
                    ],
                    "responses": {
                      "200": { "description": "JSON analysis report with issues and security summary" },
                      "400": { "description": "Invalid project folder" },
                      "401": { "description": "Unauthorized" },
                      "500": { "description": "Analysis failed" }
                    }
                  }
                },
                "/api/v1/scans": {
                  "post": {
                    "summary": "Analyze project and persist scan in SQLite",
                    "parameters": [
                      { "name": "project", "in": "query", "required": false, "schema": { "type": "string" } }
                    ],
                    "responses": {
                      "201": { "description": "Scan saved with projectId and scanId" },
                      "400": { "description": "Invalid project folder" },
                      "401": { "description": "Unauthorized" },
                      "500": { "description": "Scan could not be analyzed or saved" }
                    }
                  }
                },
                "/api/v1/scans/{scanId}": {
                  "get": {
                    "summary": "Load a saved scan and its issues",
                    "parameters": [
                      { "name": "scanId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Saved scan details and issues" },
                      "400": { "description": "Invalid scanId" },
                      "404": { "description": "Scan not found" }
                    }
                  }
                },
                "/api/v1/projects/{projectId}/scans": {
                  "get": {
                    "summary": "List saved scans for a project (newest first)",
                    "parameters": [
                      { "name": "projectId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Project scan history" },
                      "400": { "description": "Invalid projectId" },
                      "404": { "description": "Project not found" }
                    }
                  }
                },
                "/api/v1/projects/{projectId}/baseline": {
                  "get": {
                    "summary": "Get current project baseline",
                    "parameters": [
                      { "name": "projectId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Baseline scan metadata or null" },
                      "404": { "description": "Project not found" }
                    }
                  },
                  "put": {
                    "summary": "Create or replace project baseline",
                    "parameters": [
                      { "name": "projectId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Baseline updated" },
                      "400": { "description": "Invalid projectId or scanId" },
                      "404": { "description": "Project or scan not found" },
                      "415": { "description": "Content-Type must be application/json" }
                    }
                  },
                  "patch": {
                    "summary": "Update an existing project baseline",
                    "parameters": [
                      { "name": "projectId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Baseline updated" },
                      "400": { "description": "Invalid projectId or scanId" },
                      "404": { "description": "Baseline not found or scan belongs to another project" },
                      "415": { "description": "Content-Type must be application/json" }
                    }
                  },
                  "delete": {
                    "summary": "Remove baseline association (keeps scan history)",
                    "parameters": [
                      { "name": "projectId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "204": { "description": "Baseline removed" },
                      "404": { "description": "Baseline not found" }
                    }
                  }
                },
                "/api/v1/scans/compare/{previousScanId}/{currentScanId}": {
                  "get": {
                    "summary": "Compare two scans in the same project",
                    "parameters": [
                      { "name": "previousScanId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } },
                      { "name": "currentScanId", "in": "path", "required": true, "schema": { "type": "integer", "minimum": 1 } }
                    ],
                    "responses": {
                      "200": { "description": "Regression comparison summary" },
                      "400": { "description": "Invalid, identical, or cross-project scan IDs" },
                      "404": { "description": "One or both scans not found" }
                    }
                  }
                }
              }
            }
            """;
}
