package ru.itmo.vehicle.web;

import org.springframework.web.bind.annotation.*;
import ru.itmo.vehicle.config.CacheStatisticsLogger;
import ru.itmo.vehicle.domain.UserPrincipal;
import ru.itmo.vehicle.exception.UnauthorizedException;

@RestController @RequestMapping("/api/admin/cache-statistics")
public class CacheStatisticsController {
    private final CacheStatisticsLogger logger;
    public CacheStatisticsController(CacheStatisticsLogger logger) { this.logger = logger; }
    @PostMapping public State configure(@RequestParam boolean enabled,
            @SessionAttribute(AuthInterceptor.SESSION_USER) UserPrincipal user) {
        if (!user.isAdmin()) throw new UnauthorizedException("Требуются права администратора");
        logger.setEnabled(enabled);
        System.out.println("JPA L2 cache statistics logging enabled=" + enabled);
        return state();
    }
    @GetMapping public State state(@SessionAttribute(AuthInterceptor.SESSION_USER) UserPrincipal user) {
        if (!user.isAdmin()) throw new UnauthorizedException("Требуются права администратора");
        return state();
    }
    private State state() { return new State(logger.isEnabled(), logger.getHits(), logger.getMisses()); }
    public record State(boolean enabled, long hits, long misses) { }
}
