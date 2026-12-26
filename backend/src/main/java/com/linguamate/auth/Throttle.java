package com.linguamate.auth;

import com.linguamate.common.ApiFailure;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
class Throttle {
    private final Map<String,Integer> counters = new HashMap<>();
    private long minute;
    synchronized void check(String key,int max) {
        long now = Instant.now().getEpochSecond()/60;
        if (minute != now) { minute=now; counters.clear(); }
        if (counters.size()>=10000 || counters.merge(key,1,Integer::sum)>max)
            throw new ApiFailure(ApiFailure.Code.RATE_LIMITED,Instant.ofEpochSecond((now+1)*60));
    }
}
