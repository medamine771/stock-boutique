package fr.stock;

import java.security.Principal;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class SessionController {
    private final StockAccounts accounts;

    SessionController(StockAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/login")
    String login(Principal principal) {
        return principal == null ? "login" : "redirect:/";
    }

    @GetMapping("/register")
    String register(Principal principal) {
        return principal == null ? "register" : "redirect:/";
    }

    @PostMapping("/register")
    String register(Principal principal, @RequestParam(defaultValue = "") String username,
                    @RequestParam(defaultValue = "") String password,
                    @RequestParam(defaultValue = "") String confirmation,
                    RedirectAttributes redirect, Model model) {
        if (principal != null) {
            return "redirect:/";
        }
        String name = username.strip();
        if (name.length() <= 64) {
            model.addAttribute("username", name);
        }
        if (!name.matches(StockAccounts.USERNAME_PATTERN)) {
            model.addAttribute("error", "Utilisez un identifiant de 1 à 64 lettres, chiffres, points, tirets ou underscores. Commencez par une lettre ou un chiffre.");
            return "register";
        }
        if (!StockAccounts.validPassword(password) || !password.equals(confirmation)) {
            model.addAttribute("error", "Les deux mots de passe doivent être identiques et contenir au moins 12 caractères, dans la limite de 72 octets UTF-8.");
            return "register";
        }
        try {
            accounts.register(name, password);
        } catch (DuplicateKeyException exception) {
            model.addAttribute("error", "Cet identifiant est déjà utilisé.");
            return "register";
        }
        redirect.addFlashAttribute("registered", true);
        return "redirect:/login";
    }

    @GetMapping("/api/session")
    @ResponseBody
    SessionDetails session(Principal principal, CsrfToken csrf) {
        return new SessionDetails(principal.getName(), csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
    }

    record SessionDetails(String username, String headerName, String parameterName, String token) {}
}
