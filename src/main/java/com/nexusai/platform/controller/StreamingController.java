package com.nexusai.platform.controller;

import com.nexusai.platform.dto.Post;
import com.nexusai.platform.service.PostService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/stream")
public class StreamingController {

    private final PostService postService;

    public StreamingController(PostService postService) {
        this.postService = postService;
    }

    @GetMapping(value = "/posts", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<Post> streamPosts() {
        return postService.streamPosts()
                .doOnNext(p -> System.out.println("Streaming post: " + p.getId()));
    }
}
