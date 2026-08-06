package am.sci.ipia.lemp.ontapp.service;

import am.sci.ipia.lemp.ontapp.model.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class MessageService {
    
    private static final Logger logger = LoggerFactory.getLogger(MessageService.class);
    private final ConcurrentMap<Long, Message> messages = new ConcurrentHashMap<>();
    private long nextId = 1;
    
    public Message saveMessage(String content) {
        Message message = new Message();
        message.setId(nextId++);
        message.setContent(content);
        message.setAuthor("Anonymous");
        message.setTimestamp(java.time.LocalDateTime.now());
        
        messages.put(message.getId(), message);
        logger.info("Message saved with ID: {}", message.getId());
        return message;
    }
    
    public List<Message> getAllMessages() {
        return new ArrayList<>(messages.values());
    }
    
    public Message getMessageById(Long id) {
        return messages.get(id);
    }
    
    public boolean deleteMessage(Long id) {
        Message removed = messages.remove(id);
        if (removed != null) {
            logger.info("Message deleted with ID: {}", id);
            return true;
        }
        return false;
    }
}
