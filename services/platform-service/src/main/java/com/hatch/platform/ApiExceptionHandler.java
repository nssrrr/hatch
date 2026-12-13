package com.hatch.platform;

import com.hatch.platform.flow.FlowNotFoundException;
import com.hatch.platform.flow.FlowProblemsException;
import com.hatch.platform.flow.InvalidFlowException;
import com.hatch.platform.team.AlreadyOnTeamException;
import com.hatch.platform.team.EmailNotConfirmedException;
import com.hatch.platform.team.InvalidInviteException;
import com.hatch.platform.team.InviteExpiredException;
import com.hatch.platform.team.InviteForSomeoneElseException;
import com.hatch.platform.team.InviteNotFoundException;
import com.hatch.platform.team.NotOnTeamException;
import com.hatch.platform.team.OwnerStaysException;
import com.hatch.platform.workspace.NotWorkspaceOwnerException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// platform-service's one exception handler. Each answer's detail is written for the customer, because the frontend shows it.
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(FlowNotFoundException.class)
    ProblemDetail flowNotFound(FlowNotFoundException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This bot doesn't exist in this workspace.");
    }

    @ExceptionHandler(InvalidFlowException.class)
    ProblemDetail invalidFlow(InvalidFlowException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    // problems: [{ nodeId, message }], so the builder can show each one on its step
    @ExceptionHandler(FlowProblemsException.class)
    ProblemDetail flowProblems(FlowProblemsException refused) {
        log.info(refused.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Your bot isn't ready to go live yet.");
        problem.setProperty("problems", refused.problems());
        return problem;
    }

    @ExceptionHandler(NotWorkspaceOwnerException.class)
    ProblemDetail notOwner(NotWorkspaceOwnerException refused) {
        log.info(refused.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Only the workspace's owner can manage the team.");
    }

    @ExceptionHandler(InvalidInviteException.class)
    ProblemDetail invalidInvite(InvalidInviteException invalid) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, invalid.getMessage());
    }

    @ExceptionHandler(AlreadyOnTeamException.class)
    ProblemDetail alreadyOnTeam(AlreadyOnTeamException duplicate) {
        log.info(duplicate.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, duplicate.email() + " is already on this team.");
    }

    @ExceptionHandler(InviteNotFoundException.class)
    ProblemDetail inviteNotFound(InviteNotFoundException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This invite link doesn't work any more. It may have been used already, or replaced by a newer one.");
    }

    @ExceptionHandler(InviteExpiredException.class)
    ProblemDetail inviteExpired(InviteExpiredException expired) {
        log.info(expired.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, "This invite has expired. Ask for a new link.");
    }

    // code: the join page offers Sign out for this one, since signing in again is how Keycloak asks for the confirmation
    @ExceptionHandler(EmailNotConfirmedException.class)
    ProblemDetail emailNotConfirmed(EmailNotConfirmedException refused) {
        log.info(refused.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Confirm your email address before you join. Sign out and sign in again, follow the link we email you, then open this invite again.");
        problem.setProperty("code", "email-not-confirmed");
        return problem;
    }

    @ExceptionHandler(InviteForSomeoneElseException.class)
    ProblemDetail inviteForSomeoneElse(InviteForSomeoneElseException refused) {
        log.info(refused.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "This invite is for " + refused.invitedEmail() + ". Sign in with that address to join.");
    }

    @ExceptionHandler(NotOnTeamException.class)
    ProblemDetail notOnTeam(NotOnTeamException missing) {
        log.info(missing.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This person isn't on the team any more.");
    }

    @ExceptionHandler(OwnerStaysException.class)
    ProblemDetail ownerStays(OwnerStaysException refused) {
        log.info(refused.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The workspace's owner can't leave it or be removed.");
    }
}
