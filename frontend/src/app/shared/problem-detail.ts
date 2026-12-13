// Spring's ProblemDetail: our services write `detail` for the user to read. `code` marks a problem the page handles
// in its own way, such as `email-not-confirmed` on joining a workspace.
export interface ProblemDetail {
  detail?: string;
  code?: string;
}
