package cn.agri.controller;

import cn.agri.service.*;
import cn.agri.web.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RecommendationController {
    private final BuyerTagCatalog tags;
    private final FarmerTagCatalog farmerTags;
    private final FavoriteService favorites;
    private final SessionUser session;
    public RecommendationController(BuyerTagCatalog tags,FarmerTagCatalog farmerTags,FavoriteService favorites,SessionUser session) {
        this.tags=tags;this.favorites=favorites;this.session=session;
        this.farmerTags=farmerTags;
    }
    @GetMapping("/buyer-tags") public Object tags() { return tags.groups(); }
    @GetMapping("/farmer-tags") public Object farmerTags() { return farmerTags.groups(); }
    @GetMapping("/favorites") public Object favorites(HttpServletRequest r) { return favorites.list(session.require(r)); }
    @PutMapping("/favorites/{product}") public void add(@PathVariable long product,HttpServletRequest r) { favorites.add(session.require(r),product); }
    @DeleteMapping("/favorites/{product}") public void remove(@PathVariable long product,HttpServletRequest r) { favorites.remove(session.require(r),product); }
}
