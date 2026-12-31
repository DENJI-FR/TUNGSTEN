package com.phonepulse.monitor.storage;

interface ICacheTrimService {
    void destroy() = 16777114;
    String trimAllCaches(long targetFreeBytes) = 1;
}
