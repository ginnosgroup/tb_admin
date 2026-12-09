package org.zhinanzhen.b.dao;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.zhinanzhen.b.dao.pojo.ServiceOrderOfferRecognitionDO;

public interface ServiceOrderOfferRecognitionDAO {
    int upsert(ServiceOrderOfferRecognitionDO record);
    int complete(@Param("serviceOrderId") int serviceOrderId, @Param("filePath") String filePath,
                 @Param("status") String status,
                 @Param("fields") String fields, @Param("error") String error);
    int deleteByFilePath(@Param("filePath") String filePath);
    List<ServiceOrderOfferRecognitionDO> listByOrderIdsAndFilePaths(
            @Param("serviceOrderIds") List<Integer> serviceOrderIds, @Param("paths") List<String> paths);
}
