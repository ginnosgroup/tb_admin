package org.zhinanzhen.b.service.pojo;

import java.util.Date;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

@Data
public class ServiceOrderOfferRecognitionDTO {
    private Long id;
    private Integer serviceOrderId;
    private String filePath;
    private String fileName;
    private int uploadAdminUserId;
    private String recognitionStatus;
    private JsonNode offerFields;
    private String errorMessage;
    private Date gmtCreate;
    private Date gmtModify;
}
