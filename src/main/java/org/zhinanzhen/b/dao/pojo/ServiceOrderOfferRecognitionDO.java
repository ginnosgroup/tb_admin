package org.zhinanzhen.b.dao.pojo;

import java.util.Date;
import lombok.Data;

@Data
public class ServiceOrderOfferRecognitionDO {
    private Long id;
    private String filePath;
    private String fileName;
    private int uploadAdminUserId;
    private String recognitionStatus;
    private String offerFieldsJson;
    private String errorMessage;
    private Date gmtCreate;
    private Date gmtModify;
}
