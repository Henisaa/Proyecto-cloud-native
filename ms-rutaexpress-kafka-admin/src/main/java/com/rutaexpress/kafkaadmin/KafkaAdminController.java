package com.rutaexpress.kafkaadmin;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api/kafka-admin")
public class KafkaAdminController {

    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/cluster")
    public Map<String, Object> cluster() throws ExecutionException, InterruptedException, TimeoutException {
        return service.cluster();
    }

    @GetMapping("/topics")
    public List<String> topics() throws ExecutionException, InterruptedException, TimeoutException {
        return service.topics();
    }

    @GetMapping("/topics/{name}")
    public Map<String, Object> describe(@PathVariable String name) throws ExecutionException, InterruptedException, TimeoutException {
        return service.describe(name);
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody TopicRequest request) throws ExecutionException, InterruptedException, TimeoutException {
        return service.create(request);
    }

    @DeleteMapping("/topics/{name}")
    public Map<String, Object> delete(
        @PathVariable String name,
        @RequestParam(defaultValue = "false") boolean force
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.deleteTopic(name, force);
    }

    @PostMapping("/topology")
    public List<String> topology() throws ExecutionException, InterruptedException, TimeoutException {
        return service.reconcile();
    }

    @PutMapping("/topics/{name}/partitions")
    public Map<String, Object> partitions(
        @PathVariable String name,
        @Valid @RequestBody PartitionRequest request
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.partitions(name, request.partitions());
    }

    @PutMapping("/topics/{name}/retention")
    public Map<String, Object> retention(
        @PathVariable String name,
        @Valid @RequestBody TopicRetention request
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.retention(name, request);
    }

    @PutMapping("/topics/{name}/configs")
    public Map<String, Object> updateConfigs(
        @PathVariable String name,
        @Valid @RequestBody TopicConfigUpdateRequest request
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.updateConfigs(name, request);
    }

    @DeleteMapping("/topics/{name}/configs/{configKey}")
    public Map<String, Object> deleteConfig(
        @PathVariable String name,
        @PathVariable String configKey
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.deleteConfig(name, configKey);
    }

    @GetMapping("/groups")
    public List<Map<String, Object>> groups() throws ExecutionException, InterruptedException, TimeoutException {
        return service.listGroups();
    }

    @GetMapping("/groups/{group}")
    public Map<String, Object> describeGroup(@PathVariable String group) throws ExecutionException, InterruptedException, TimeoutException {
        return service.describeGroup(group);
    }

    @GetMapping("/groups/{group}/lag")
    public List<Map<String, Object>> lag(@PathVariable String group) throws ExecutionException, InterruptedException, TimeoutException {
        return service.lag(group);
    }

    @PostMapping("/groups/{group}/reset-offsets")
    public Map<String, Object> resetGroupOffsets(
        @PathVariable String group,
        @Valid @RequestBody ResetOffsetsRequest request
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.resetGroupOffsets(group, request);
    }

    @DeleteMapping("/groups/{group}")
    public Map<String, Object> deleteGroup(
        @PathVariable String group,
        @RequestParam(defaultValue = "false") boolean force
    ) throws ExecutionException, InterruptedException, TimeoutException {
        return service.deleteGroup(group, force);
    }
}
