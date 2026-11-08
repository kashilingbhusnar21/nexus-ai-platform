package com.nexusai.platform.sql;

import com.nexusai.platform.dto.AiSqlRequest;
import com.nexusai.platform.dto.AiSqlResponse;
import reactor.core.publisher.Mono;

public interface AiSqlService {

    Mono<AiSqlResponse> process(AiSqlRequest request);
}
