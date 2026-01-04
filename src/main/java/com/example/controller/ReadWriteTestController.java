package com.example.controller;

import com.example.annotation.CacheUserBinlogPosition;
import com.example.annotation.MonotonicRead;
import com.example.annotation.ReadSelfWrite;
import com.example.entity.User;
import com.example.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据库连接测试控制器
 */
@RestController
@RequestMapping("/api/test")
public class ReadWriteTestController {

    /**
     * 应用健康检查
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> result = new HashMap<>();
        result.put("status", "UP");
        result.put("message", "应用运行正常");
        result.put("timestamp", System.currentTimeMillis());
        return ResponseEntity.ok(result);
    }

    @Autowired
    private UserService userService;


    /**
     * 测试写操作（写入主库）
     */
    @PostMapping("/write")
    @Transactional
    @CacheUserBinlogPosition
    public ResponseEntity<Map<String, Object>> testWrite(@RequestParam String username,
                                                         @RequestParam String email,
                                                         @RequestParam String phone
                                                         ) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPhone(phone);
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        user.setVersion(1);

        boolean result = userService.save(user);

        Map<String, Object> response = new HashMap<>();
        response.put("success", result);
        response.put("message", result ? "写入主库成功" : "写入主库失败");
        response.put("dataSource", "MASTER (写库)");
        response.put("user", user);

        return ResponseEntity.ok(response);
    }

    /**
     * 测试读操作（从库读取）
     */
    @GetMapping("/read")
    @ReadSelfWrite
    @MonotonicRead
    public ResponseEntity<Map<String, Object>> testRead(@RequestParam(required = false) Long userId) {
        List<User> users = userService.list();

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("count", users.size());
        response.put("users", users);
        response.put("userId", userId);

        return ResponseEntity.ok(response);
    }


    @Transactional
    @GetMapping("/readWrite")
    public ResponseEntity<Map<String, Object>> readWrite() {
        List<User> users = userService.list();

        User user = new User();
        user.setUsername("userName");
        user.setEmail("email");
        user.setPhone("13800138000");
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        user.setVersion(1);

        userService.save(user);


        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "读写");
        response.put("dataSource", "读写");
        response.put("count", users.size());
        response.put("users", users);

        return ResponseEntity.ok(response);
    }


    @Transactional
    @GetMapping("/writeRead")
    public ResponseEntity<Map<String, Object>> writeRead() {
        User user = new User();
        user.setUsername("userName");
        user.setEmail("email");
        user.setPhone("13800138000");
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        user.setVersion(1);
        userService.save(user);

        List<User> users = userService.list();

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "写读");
        response.put("dataSource", "写读");
        response.put("count", users.size());
        response.put("users", users);

        return ResponseEntity.ok(response);
    }

    /**
     * 测试读写分离状态
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getReadWriteStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("architecture", "一主两从读写分离");
        status.put("shardingsphere", "已启用");
        status.put("loadBalancer", "RANDOM");
        status.put("master", "124.222.36.139:3306");
        status.put("slaves", new String[]{"124.222.36.139:3307 (slave1)", "124.222.36.139:3307 (slave2)"});
        status.put("description", "写操作路由到主库，读操作随机分配到从库");

        return ResponseEntity.ok(status);
    }

    /**
     * 测试更新操作（写入主库）
     */
    @PutMapping("/update/{id}")
    public ResponseEntity<Map<String, Object>> testUpdate(@PathVariable Long id,
                                                          @RequestParam String username) {
        User user = userService.getById(id);
        if (user == null) {
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "用户不存在");
            return ResponseEntity.badRequest().body(response);
        }

        user.setUsername(username);
        user.setUpdateTime(LocalDateTime.now());

        boolean result = userService.updateById(user);


        Map<String, Object> response = new HashMap<>();
        response.put("success", result);
        response.put("message", result ? "更新主库成功" : "更新主库失败");
        response.put("dataSource", "MASTER (写库)");
        response.put("user", user);

        return ResponseEntity.ok(response);
    }


}
