package fr.stock;

import java.security.Principal;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
class SessionController {
    @GetMapping("/login")
    String login(Principal principal) {
        return principal == null ? "login" : "redirect:/";
    }

    @GetMapping("/api/session")
    @ResponseBody
    SessionDetails session(Principal principal, CsrfToken csrf) {
        return new SessionDetails(principal.getName(), csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
    }

    record SessionDetails(String username, String headerName, String parameterName, String token) {}
}
