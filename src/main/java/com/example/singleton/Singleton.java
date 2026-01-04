package com.example.singleton;

import com.example.context.SpringContext;
import com.example.service.BinlogPositionService;

public class Singleton {

    private static class BinlogPositionServiceHolder {
        private static final BinlogPositionService INSTANCE = SpringContext.getBean(BinlogPositionService.class);
    }

    public static BinlogPositionService getBinlogPositionServiceInstance() {
        return BinlogPositionServiceHolder.INSTANCE;
    }

}
