package org.zhinanzhen.b.dao;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.zhinanzhen.b.dao.pojo.ServiceOrderOfferRecognitionDO;

public interface ServiceOrderOfferRecognitionDAO {
    int add(ServiceOrderOfferRecognitionDO record);
    int complete(@Param("id") long id, @Param("status") String status,
                 @Param("fields") String fields, @Param("error") String error);
    int deleteByFilePath(@Param("filePath") String filePath);
    List<ServiceOrderOfferRecognitionDO> listByFilePaths(@Param("paths") List<String> paths);
}
