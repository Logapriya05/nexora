package com.nexora.follows.api;

import com.nexora.follows.service.FollowService;
import com.nexora.follows.service.FollowService.FollowedProductDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Followed products", description = "Products the logged-in user follows")
@RestController
@RequestMapping("/api/v1/followed-products")
public class FollowController {

    private final FollowService follows;

    public FollowController(FollowService follows) {
        this.follows = follows;
    }

    @GetMapping
    public List<FollowedProductDto> list() {
        return follows.list();
    }

    @Operation(summary = "Follow a product; repeating it changes nothing")
    @PutMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void follow(@PathVariable @Min(1) long productId) {
        follows.follow(productId);
    }

    @Operation(summary = "Stop following a product; repeating it changes nothing")
    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollow(@PathVariable @Min(1) long productId) {
        follows.unfollow(productId);
    }
}
