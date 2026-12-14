package fr.stock;

import java.security.Principal;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    String register(Principal principal, @RequestParam(defaultValue = "") String email,
                    @RequestParam(defaultValue = "") String password,
                    @RequestParam(defaultValue = "") String confirmation,
                    RedirectAttributes redirect, Model model) {
        if (principal != null) {
            return "redirect:/";
        }
        String address = email.strip();
        if (address.length() <= 254) {
            model.addAttribute("email", address);
        }
        if (!accounts.validEmail(address)) {
            model.addAttribute("error", "Saisissez une adresse e-mail valide.");
            return "register";
        }
        if (!StockAccounts.validPassword(password) || !password.equals(confirmation)) {
            model.addAttribute("error", "Les deux mots de passe doivent être identiques et contenir au moins 8 caractères, dans la limite de 72 octets UTF-8.");
            return "register";
        }
        try {
            accounts.register(address, password);
        } catch (DuplicateKeyException exception) {
            model.addAttribute("error", "Cette adresse e-mail est déjà utilisée.");
            return "register";
        }
        redirect.addFlashAttribute("registered", true);
        redirect.addFlashAttribute("loginEmail", address);
        return "redirect:/login";
    }

    @GetMapping("/account/email")
    String accountEmail(@AuthenticationPrincipal StockUser user) {
        return accounts.email(user.ownerId()).isPresent() ? "redirect:/" : "account-email";
    }

    @PostMapping("/account/email")
    String accountEmail(@AuthenticationPrincipal StockUser user, @RequestParam(defaultValue = "") String email,
                        @RequestParam(defaultValue = "") String password, Model model) {
        if (accounts.email(user.ownerId()).isPresent()) {
            return "redirect:/";
        }

        String address = email.strip();
        if (address.length() <= 254) {
            model.addAttribute("email", address);
        }
        if (!accounts.validEmail(address)) {
            model.addAttribute("error", "Saisissez une adresse e-mail valide.");
            return "account-email";
        }
        if (!accounts.matchesPassword(user.ownerId(), password)) {
            model.addAttribute("error", "Mot de passe incorrect.");
            return "account-email";
        }
        try {
            accounts.addEmail(user.ownerId(), address);
        } catch (DuplicateKeyException exception) {
            model.addAttribute("error", "Cette adresse e-mail est déjà utilisée.");
            return "account-email";
        }
        return "redirect:/";
    }

    @GetMapping("/api/session")
    @ResponseBody
    SessionDetails session(@AuthenticationPrincipal StockUser user, CsrfToken csrf) {
        var email = accounts.email(user.ownerId());
        return new SessionDetails(email.orElse(user.getUsername()), email.isPresent(),
                csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
    }

    record SessionDetails(String username, boolean hasEmail, String headerName, String parameterName, String token) {}
}
