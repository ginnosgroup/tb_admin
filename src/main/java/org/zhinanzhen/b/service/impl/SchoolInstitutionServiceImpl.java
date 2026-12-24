package org.zhinanzhen.b.service.impl;

import com.ikasoa.core.ErrorCodeEnum;
import com.ikasoa.core.utils.ListUtil;
import com.ikasoa.core.utils.ObjectUtil;
import com.ikasoa.core.utils.StringUtil;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.controller.BaseCommissionOrderController;
import org.zhinanzhen.b.dao.*;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.SchoolInstitutionService;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.tb.service.ServiceException;
import org.zhinanzhen.tb.service.impl.BaseService;
import org.zhinanzhen.tb.utils.WXWorkAPI;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Created with IntelliJ IDEA.
 * Date: 2021/04/01 17:56
 * Description:
 * Version: V1.0
 */
@Service
public class SchoolInstitutionServiceImpl extends BaseService implements SchoolInstitutionService{

    @Resource
    private SchoolInstitutionDAO schoolInstitutionDAO;

    @Resource
    private SchoolInstitutionLocationDAO schoolInstitutionLocationDAO;

    @Resource
    private SchoolCourseDAO schoolCourseDAO;

    @Resource
    private CommissionOrderDAO commissionOrderDao;

    @Resource
    private SubagencyDAO subagencyDao;

    @Resource
    private SchoolSettingNewDAO schoolSettingNewDAO;

    @Resource
    private SchoolAttachmentsDAO schoolAttachmentsDao;

    @Resource
    private SchoolInstitutionCommentDAO schoolInstitutionCommentDAO;

    @Autowired
    private SqlSessionFactory sqlSessionFactory;

    @Override
	public List<SchoolInstitutionDTO> listSchoolInstitutionDTO(String name, String type, String code,
			Boolean isCooperative, Boolean isFreeze, int pageNum, int pageSize, String orderBy, String keyword) {
        if ( pageNum < 0 )
            pageNum = DEFAULT_PAGE_NUM;
        if ( pageSize < 0 )
            pageSize = DEFAULT_PAGE_SIZE;
        if (StringUtil.isBlank(orderBy))
            orderBy = "ORDER BY gmt_create DESC";
        else if (StringUtil.equals(orderBy, "cooperative"))
            orderBy = "ORDER BY is_cooperative DESC, gmt_create DESC";
        else
            orderBy = "ORDER BY institution_trading_name ASC, institution_name ASC";
		List<SchoolInstitutionDO> schoolInstitutionDOS = schoolInstitutionDAO.listSchoolInstitutionDO(name, type, code,
				isCooperative, isFreeze, pageNum * pageSize, pageSize, orderBy, keyword);
        List<SchoolInstitutionDTO> schoolInstitutionDTOS = new ArrayList<>();
        if (schoolInstitutionDOS == null)
            return null;
        for (SchoolInstitutionDO si : schoolInstitutionDOS){
            SchoolInstitutionDTO schoolInstitutionDTO = mapper.map(si,SchoolInstitutionDTO.class);
            //schoolInstitutionDTO = putSchoolInfo(schoolInstitutionDTO,si.getId(),null);//学校课程和校区

            //先把这里注释掉，list速度比较慢
            //putAttachmentsSettingInfo(schoolInstitutionDTO);//添加合同，历史setting，setting

            String tradingName = si.getInstitutionTradingName();
            if (tradingName != null && tradingName.contains(";"))
                schoolInstitutionDTO.setInstitutionTradingName(tradingName.replaceAll("; ","/"));
            else if (tradingName != null && tradingName.contains(","))
                schoolInstitutionDTO.setInstitutionTradingName(tradingName.replaceAll(", ","/"));

            schoolInstitutionDTOS.add(schoolInstitutionDTO);
        }
        return schoolInstitutionDTOS;
    }

    @Override
    public SchoolInstitutionDTO getSchoolInstitutionById(Integer id) {
        SchoolInstitutionDO schoolInstitutionDO = schoolInstitutionDAO.getSchoolInstitutionById(id);
        if (schoolInstitutionDO == null)
            return  null;
        SchoolInstitutionDTO schoolInstitutionDTO = mapper.map(schoolInstitutionDO,SchoolInstitutionDTO.class);
        schoolInstitutionDTO = putSchoolInfo(schoolInstitutionDTO,schoolInstitutionDO.getId(),null);//学校课程和校区

        putAttachmentsSettingInfo(schoolInstitutionDTO);//添加合同，历史setting，setting

        return schoolInstitutionDTO;
    }

    @Override
    public List<String> getTradingNamesById(Integer id) {
        List<String> tradingNames = new ArrayList<>();
        SchoolInstitutionDO schoolInstitutionDO = schoolInstitutionDAO.getTradingNameById(id);
        String tradingName = schoolInstitutionDO.getInstitutionTradingName();
        if (StringUtil.isNotEmpty(tradingName) && tradingName.contains(";"))
            tradingNames = ListUtil.buildArrayList(tradingName.split(";"));
        else if (StringUtil.isNotEmpty(tradingName) && tradingName.contains(","))
            tradingNames = ListUtil.buildArrayList(tradingName.split(","));
        else if (StringUtil.isEmpty(tradingName) || "null".equalsIgnoreCase(tradingName) || "n/a".equalsIgnoreCase(tradingName))
            tradingNames.add(schoolInstitutionDO.getInstitutionName());
        else if (StringUtil.isNotEmpty(tradingName) && tradingName.contains("/"))
            tradingNames = ListUtil.buildArrayList(tradingName.split("/"));
        else
            tradingNames.add(tradingName);
        for (int i = 0 ; i < tradingNames.size() ; i++){
            tradingNames.set(i, tradingNames.get(i).trim());
        }
        return tradingNames;
    }

    @Override
    public SchoolInstitutionDTO getSchoolInstitutionByCode(String code) {
        SchoolInstitutionDO schoolInstitutionDO = schoolInstitutionDAO.getSchoolInstitutionByCode(code);
        if (schoolInstitutionDO == null)
            return  null;
        SchoolInstitutionDTO schoolInstitutionDTO = mapper.map(schoolInstitutionDO,SchoolInstitutionDTO.class);
        schoolInstitutionDTO = putSchoolInfo(schoolInstitutionDTO,schoolInstitutionDO.getId(),null);
        return schoolInstitutionDTO;
    }

	@Override
	public int count(String name, String type, String code, Boolean isCooperative, Boolean isFreeze, String keyword) {
		return schoolInstitutionDAO.count(name, type, code, isCooperative, isFreeze, keyword);
	}

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean update(SchoolInstitutionDTO schoolInstitutionDto) throws ServiceException {
        if (schoolInstitutionDto == null){
            ServiceException se = new ServiceException("SchoolInstitutionDTO is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            SchoolInstitutionDO schoolInstitutionDo = mapper.map(schoolInstitutionDto,SchoolInstitutionDO.class);
			SchoolInstitutionDO _schoolInstitutionDo = schoolInstitutionDAO
					.getSchoolInstitutionById(schoolInstitutionDo.getId());
            if (schoolInstitutionDAO.update(schoolInstitutionDo)){
				// 发送通知信息
				if (ObjectUtil.isNotNull(schoolInstitutionDto) && schoolInstitutionDto.isCooperative()
						&& !_schoolInstitutionDo.isCooperative()) {
					List<SchoolSettingNewDO> schoolSettingNewList = schoolSettingNewDAO
							.list(schoolInstitutionDto.getId(), null);
					String settingString = "";
					for (SchoolSettingNewDO schoolSettingNewDo : schoolSettingNewList)
						settingString += getSchoolSettingString(schoolSettingNewDo);
					if (StringUtil.isNotEmpty(settingString))
						settingString = StringUtil.merge("commission规则为：", settingString);
					WXWorkAPI.sendWecomRotMsg(StringUtil.merge("各位顾问:\n系统新增合作院校，学校",
							getTradingNamesById(schoolInstitutionDto.getId()), "．\n", settingString));
				}
                List<SchoolInstitutionLocationDTO> schoolInstitutionLocationDTOS =  schoolInstitutionDto.getSchoolInstitutionLocationDTOS();
                SqlSession session = sqlSessionFactory.openSession(ExecutorType.BATCH,false);
                SchoolInstitutionLocationDAO institutionLocationMapper = session.getMapper(SchoolInstitutionLocationDAO.class);
                if (schoolInstitutionLocationDTOS == null)
                    return true;
                int size = schoolInstitutionLocationDTOS.size();
                for (int i = 0 ; i < size ; i++) {
                    SchoolInstitutionLocationDO institutionLocation = mapper.map(schoolInstitutionLocationDTOS.get(i),SchoolInstitutionLocationDO.class);
                    institutionLocation.setProviderCode(schoolInstitutionDo.getCode());
                    institutionLocation.setProviderId(schoolInstitutionDo.getId());
                    institutionLocationMapper.add(institutionLocation);
                }
                session.commit();
                session.clearCache();
                return true;
            }
            return false;
        }catch (Exception e){
            e.printStackTrace();
            throw new ServiceException(e);
        }

    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int add(SchoolInstitutionDTO schoolInstitutionDto) throws ServiceException {
        if (schoolInstitutionDto == null){
            ServiceException se = new ServiceException("SchoolInstitutionDTO is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            SchoolInstitutionDO schoolInstitutionDo = mapper.map(schoolInstitutionDto,SchoolInstitutionDO.class);
            if (schoolInstitutionDAO.add(schoolInstitutionDo) > 0){
            	// 发送通知信息
				if (ObjectUtil.isNotNull(schoolInstitutionDo) && schoolInstitutionDo.isCooperative()) {
					List<SchoolSettingNewDO> schoolSettingNewList = schoolSettingNewDAO
							.list(schoolInstitutionDo.getId(), false);
					String settingString = "";
					for (SchoolSettingNewDO schoolSettingNewDo : schoolSettingNewList)
						settingString += getSchoolSettingString(schoolSettingNewDo);
					if (StringUtil.isNotEmpty(settingString))
						settingString = StringUtil.merge("commission规则为：", settingString);
					WXWorkAPI.sendWecomRotMsg(StringUtil.merge("各位顾问:\n系统新增合作院校，学校",
							getTradingNamesById(schoolInstitutionDo.getId()), "．\n", settingString));
				}
            	schoolInstitutionDto.setId(schoolInstitutionDo.getId());
                List<SchoolInstitutionLocationDTO> schoolInstitutionLocationDTOS =  schoolInstitutionDto.getSchoolInstitutionLocationDTOS();
                SqlSession session = sqlSessionFactory.openSession(ExecutorType.BATCH,false);
                SchoolInstitutionLocationDAO institutionLocationMapper = session.getMapper(SchoolInstitutionLocationDAO.class);
                if (schoolInstitutionLocationDTOS == null)
                    return schoolInstitutionDto.getId();
                int size = schoolInstitutionLocationDTOS.size();
                for (int i = 0 ; i < size ; i++) {
                    SchoolInstitutionLocationDO institutionLocation = mapper.map(schoolInstitutionLocationDTOS.get(i),SchoolInstitutionLocationDO.class);
                    institutionLocation.setProviderCode(schoolInstitutionDo.getCode());
                    institutionLocation.setProviderId(schoolInstitutionDo.getId());
                    institutionLocationMapper.add(institutionLocation);
                }
                session.commit();
                session.clearCache();
                return schoolInstitutionDto.getId();
            }
            return 0;
        }catch (Exception e){
            e.printStackTrace();
            return 0;
        }
    }

    @Override
    public boolean delete(int id) {
        return schoolInstitutionDAO.delete(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int addSetting(SchoolSettingNewDTO schoolSettingNewDTO) {
        Date startDate = schoolSettingNewDTO.getStartDate();
        Date endDate = schoolSettingNewDTO.getEndDate();
        String Parameters = schoolSettingNewDTO.getParameters();
        int providerId = schoolSettingNewDTO.getProviderId();
        String courseLevel = schoolSettingNewDTO.getCourseLevel();
        Integer courseId = schoolSettingNewDTO.getCourseId();
        int level = schoolSettingNewDTO.getLevel();
        SchoolSettingNewDO schoolSettingNewDo = mapper.map(schoolSettingNewDTO,SchoolSettingNewDO.class);
        if (schoolSettingNewDAO.add(schoolSettingNewDo) > 0){
            /*
            if (schoolSettingNewDTO.getType() == 1)
                schoolSetting1(providerId, courseLevel, courseId,level, startDate, endDate, Parameters );
            if (schoolSettingNewDTO.getType() == 2)
                schoolSetting2(providerId, courseLevel, courseId, level,startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
            if (schoolSettingNewDTO.getType() == 4)
                schoolSetting4(providerId, courseLevel, courseId,level, startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
            if (schoolSettingNewDTO.getType() == 7)
                schoolSetting7(providerId, courseLevel, courseId,level, startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
             */
            List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
            for(CommissionOrderListDO co : list) {
                SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(),co.getGmtCreate());
                if (schoolSettingNewDO == null)
                    continue;
                if (schoolSettingNewDTO.getType() == 1)
                    schoolSetting1(co, schoolSettingNewDO);
                if (schoolSettingNewDTO.getType() == 2)
                    schoolSetting2(co, schoolSettingNewDO, list.size());
                if (schoolSettingNewDTO.getType() == 4)
                    schoolSetting4(co, schoolSettingNewDO, list.size());
                if (isFixedPriceSetting(schoolSettingNewDTO.getType()))
                    schoolSettingFixedPrice(co, schoolSettingNewDO);
            }
            // 发送通知信息
			if (StringUtil.isEmpty(schoolSettingNewDTO.getCourseLevel()))
				WXWorkAPI.sendWecomRotMsg(
						StringUtil.merge("各位顾问:\n学校", getTradingNamesById(schoolSettingNewDTO.getProviderId()),
								"更新了commission规则．\n规则为：", getSchoolSettingString(schoolSettingNewDo)));
			return 1;
        }else
            return -1;
    }

    /**
     *level = 1 param: providerId,level
     *level = 2 param: providerId ,courseLevel,level
     * level = 3 param: providerId ,courseId,level
     * 返回对应级别的SchoolSettingNewDTO
     * @param providerId
     * @param level
     * @param courseLevel
     * @param courseId
     * @return  SchoolSettingNewDTO
     */
    @Override
    public SchoolSettingNewDTO getByProviderIdAndLevel(int providerId, Integer level, String courseLevel, Integer courseId) {
        List<SchoolSettingNewDO> schoolSettingNewDOs = schoolSettingNewDAO.getByProviderIdAndLevel(providerId, level, courseLevel, courseId,false);
        List<SchoolSettingNewDTO> schoolSettingNewDTOS = new ArrayList<>();
        //if (schoolSettingNewDO != null)
        //   return mapper.map(schoolSettingNewDO,SchoolSettingNewDTO.class);
        schoolSettingNewDOs.forEach(schoolSettingNewDO -> {
            schoolSettingNewDTOS.add(mapper.map(schoolSettingNewDO,SchoolSettingNewDTO.class));
        });
        return schoolSettingNewDTOS.get(1);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateSetting(SchoolSettingNewDTO schoolSettingNewDTO) throws ServiceException {
        if (schoolSettingNewDTO == null)
            throw new ServiceException(" SchoolSettingNewDTO is null");
        SchoolSettingNewDO schoolSettingNewDO = mapper.map(schoolSettingNewDTO,SchoolSettingNewDO.class);
        if (schoolSettingNewDAO.delete(schoolSettingNewDTO.getId()) > 0 && schoolSettingNewDAO.add1(schoolSettingNewDO) > 0){
            Date startDate = schoolSettingNewDTO.getStartDate();
            Date endDate = schoolSettingNewDTO.getEndDate();
            String Parameters = schoolSettingNewDTO.getParameters();
            int providerId = schoolSettingNewDTO.getProviderId();
            String courseLevel = schoolSettingNewDTO.getCourseLevel();
            Integer courseId = schoolSettingNewDTO.getCourseId();
            int level = schoolSettingNewDTO.getLevel();
            /*
            if (schoolSettingNewDTO.getType() == 1)
                schoolSetting1(providerId, courseLevel, courseId,level, startDate, endDate, Parameters);
            else if (schoolSettingNewDTO.getType() == 2)
                schoolSetting2(providerId, courseLevel, courseId, level,startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
            else if (schoolSettingNewDTO.getType() == 4)
                schoolSetting4(providerId, courseLevel, courseId,level, startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
            else if (schoolSettingNewDTO.getType() == 7)
                schoolSetting7(providerId, courseLevel, courseId,level, startDate, endDate , Parameters ,schoolSettingNewDTO.getRegisterFee(),schoolSettingNewDTO.getBookFee());
            else
                return -1;
             */
            List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
            for(CommissionOrderListDO co : list) {
                SchoolSettingNewDO _schoolSettingNewDO = returnSetting(co.getCourseId(),co.getGmtCreate());
                if (_schoolSettingNewDO == null)
                    continue;
                if (_schoolSettingNewDO.getType() == 1)
                    schoolSetting1(co, _schoolSettingNewDO);
                if (_schoolSettingNewDO.getType() == 2)
                    schoolSetting2(co, _schoolSettingNewDO, list.size());
                if (_schoolSettingNewDO.getType() == 4)
                    schoolSetting4(co, _schoolSettingNewDO, list.size());
                if (isFixedPriceSetting(_schoolSettingNewDO.getType()))
                    schoolSettingFixedPrice(co, _schoolSettingNewDO);
            }
            return 1;
        }
        return 0;
    }

    @Override
    public int deleteSetting(int id) throws ServiceException {
        if (id <= 0)
            throw new ServiceException(" id error");
        return schoolSettingNewDAO.delete(id);
    }

    @Override
    public int updateSchoolAttachments(int providerId, String contractFile1, String contractFile2, String contractFile3, String remarks) throws ServiceException {
        try {
            if (schoolInstitutionDAO.getSchoolInstitutionById(providerId) == null){
                ServiceException se = new ServiceException(providerId + " 学校id不存在!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw  se;
            }
            List<SchoolAttachmentsDO> list = schoolAttachmentsDao.listByProviderId(providerId);
            SchoolAttachmentsDO schoolAttachmentsDo = new SchoolAttachmentsDO();
            if (list.size() > 0)
                schoolAttachmentsDo = list.get(0);
            schoolAttachmentsDo.setProviderId(providerId);
            schoolAttachmentsDo.setContractFile1(contractFile1);
            schoolAttachmentsDo.setContractFile2(contractFile2);
            schoolAttachmentsDo.setContractFile3(contractFile3);
            schoolAttachmentsDo.setRemarks(remarks);
            return list.size() > 0 ? schoolAttachmentsDao.updateSchoolAttachments(schoolAttachmentsDo)
                    : schoolAttachmentsDao.addSchoolAttachments(schoolAttachmentsDo);
        }catch (Exception e){
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int updateSchoolSetting(CommissionOrderListDTO commissionOrderListDto) throws ServiceException {
        return updateSchoolSetting(commissionOrderListDto, true);
    }

    @Override
    public int updateSchoolSetting(CommissionOrderListDTO commissionOrderListDto, boolean persistCommissionOrder) throws ServiceException {
        if (commissionOrderListDto == null || commissionOrderListDto.getCourseId() == 0)
            return -1;
//        SchoolSettingNewDO schoolSettingNewDO = returnSetting(commissionOrderListDto.getCourseId(),commissionOrderListDto.getGmtCreate());
        SchoolSettingNewDO schoolSettingNewDO = returnSetting(commissionOrderListDto.getCourseId(),new Date());
        if (schoolSettingNewDO == null)
            return -2;
        Date startDate = schoolSettingNewDO.getStartDate();
        Date endDate = schoolSettingNewDO.getEndDate();
        int type = schoolSettingNewDO.getType();
        String parameters = schoolSettingNewDO.getParameters();
        int providerId = schoolSettingNewDO.getProviderId();
        String courseLevel = schoolSettingNewDO.getCourseLevel();
        Integer courseId = schoolSettingNewDO.getCourseId();
        int level = schoolSettingNewDO.getLevel();
        // 如果不在设置的时间内就不操作
//        if (commissionOrderListDto.getGmtCreate().before(startDate)
//                || commissionOrderListDto.getGmtCreate().after(endDate))
//            return -3;

        List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        if (list != null && list.size() > 1) {
            Set<Integer> serviceOrderIds = new HashSet<>();
            List<CommissionOrderListDO> distinctList = new ArrayList<>(list.size());
            for (CommissionOrderListDO item : list) {
                if (item != null && serviceOrderIds.add(item.getServiceOrderId()))
                    distinctList.add(item);
            }
            list = distinctList;
        }
        CommissionOrderListDO co = mapper.map(commissionOrderListDto,CommissionOrderListDO.class);
        if (persistCommissionOrder && co.getPerformanceRatio() < 1) {
            CommissionOrderDO counterpart = commissionOrderDao.getOtherShare(co);
            if (counterpart == null)
                throw new ServiceException("同一期留学佣金缺少顾问分成记录。");
            co.setAmount(co.getAmount() + counterpart.getAmount());
            co.setSureExpectAmount(co.getSureExpectAmount() + counterpart.getSureExpectAmount());
        }
        if (type == 1){
            //schoolSetting1(providerId, courseLevel, courseId,level, startDate, endDate, parameters);
            schoolSetting1(co, schoolSettingNewDO, persistCommissionOrder);
        }
        else if (type == 2){
            //schoolSetting2(providerId, courseLevel, courseId,level, startDate, endDate , parameters ,
            //       schoolSettingNewDO.getRegisterFee().doubleValue(),schoolSettingNewDO.getBookFee().doubleValue());
            schoolSetting2(co, schoolSettingNewDO, list.size(), persistCommissionOrder);
        }
        else if (type == 3){
            //schoolSetting3(schoolSettingDo.getSchoolName(), startDate, endDate, parameters);
        }
        else if (type == 4){
            //schoolSetting4(providerId, courseLevel, courseId,level, startDate, endDate , parameters ,
            //        schoolSettingNewDO.getRegisterFee().doubleValue(),schoolSettingNewDO.getBookFee().doubleValue());
            schoolSetting4(co, schoolSettingNewDO, list.size(), persistCommissionOrder);
        }

        else if (isFixedPriceSetting(type)) {
            schoolSettingFixedPrice(co, schoolSettingNewDO, persistCommissionOrder);
        }
        commissionOrderListDto.setExpectAmount(co.getExpectAmount());
        return 1;
    }

    @Override
    public SchoolSettingNewDTO getSchoolSettingNewById(int id) {
        SchoolSettingNewDO schoolSettingNewDO = schoolSettingNewDAO.getSchoolSettingNewById(id);
        SchoolSettingNewDTO schoolSettingNewDTO = null;
        if (schoolSettingNewDO != null)
            schoolSettingNewDTO = mapper.map(schoolSettingNewDO,SchoolSettingNewDTO.class);
        return schoolSettingNewDTO;
    }

    @Override
    public int deleteSchoolAttachments(int providerId, boolean isDeleteFile1, boolean isDeleteFile2, boolean isDeleteFile3) throws ServiceException {
        if (providerId <= 0) {
            ServiceException se = new ServiceException("providerId error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return schoolAttachmentsDao.deleteSchoolAttachments(providerId,isDeleteFile1,isDeleteFile2,isDeleteFile3);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int addComment(SchoolInstitutionCommentDTO commentDTO) throws ServiceException {
        if (commentDTO == null){
            ServiceException se = new ServiceException("SchoolInstitutionCommentDTO is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            SchoolInstitutionCommentDO commentDO = mapper.map(commentDTO,SchoolInstitutionCommentDO.class);
            if (schoolInstitutionCommentDAO.addComment(commentDO) > 0){
                commentDTO.setId(commentDO.getId());
				// 发送通知信息
				WXWorkAPI.sendWecomRotMsg(
						StringUtil.merge("各位顾问:\n学校", getTradingNamesById(commentDTO.getSchoolInstitutionId()),
								"有新的评论．\n评论内容为：", commentDTO.getContent()));
                return commentDO.getId();
            }
            return 0;
        }catch (Exception e){
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public List<SchoolInstitutionCommentDTO> listComment(int schoolInstitutionId) throws ServiceException {
        if (schoolInstitutionId <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            List<SchoolInstitutionCommentDO> comments = schoolInstitutionCommentDAO.list(schoolInstitutionId,0);//查询父级评论

            //List<SchoolInstitutionCommentDO> commentdos = new ArrayList<>();
            List<SchoolInstitutionCommentDTO> commentdtos = new ArrayList<>();
            comments.forEach(comment->{
                SchoolInstitutionCommentDTO commentDTO = mapper.map(comment,SchoolInstitutionCommentDTO.class);
                List<SchoolInstitutionCommentDO> childComment = schoolInstitutionCommentDAO.list(schoolInstitutionId,comment.getId());
                commentDTO.getCommentdos().addAll(childComment);
                commentdtos.add(commentDTO);
            });
            return commentdtos;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int deleteComment(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return schoolInstitutionCommentDAO.delete(id);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public SchoolInstitutionCommentDTO getCommentById(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            SchoolInstitutionCommentDO commentdo = schoolInstitutionCommentDAO.getCommentById(id);
            if (commentdo != null)
                return mapper.map(commentdo,SchoolInstitutionCommentDTO.class);
            return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    /**
     * 通过 courseId 和 佣金订单创建时间返回该专业所属的setting
     * 如果没有返回 null
     * @param courseId
     * @param gmtCreate
     * @return
     */
    public SchoolSettingNewDO returnSetting(int courseId, Date gmtCreate){
        SchoolCourseDO schoolCourseDO =  schoolCourseDAO.schoolCourseById(courseId);
        SchoolSettingNewDO schoolSettingNewDO = null;
        List<SchoolSettingNewDO> schoolSettingNewDOList = new ArrayList<>();
        if (schoolCourseDO != null){
            schoolSettingNewDOList = schoolSettingNewDAO.getByProviderIdAndLevel(schoolCourseDO.getProviderId(),
                    3,null,courseId, false);
            for (SchoolSettingNewDO setting : schoolSettingNewDOList){
                if (setting.getStartDate().before(gmtCreate) && setting.getEndDate().after(gmtCreate)){
                    schoolSettingNewDO = setting;
                    break;
                }
            }
            if (schoolSettingNewDO != null)
                return schoolSettingNewDO;

            schoolSettingNewDOList = schoolSettingNewDAO.getByProviderIdAndLevel(schoolCourseDO.getProviderId(),
                    2,schoolCourseDO.getCourseLevel(),null, false);
            for (SchoolSettingNewDO setting : schoolSettingNewDOList){
                if (setting.getStartDate().before(gmtCreate) && setting.getEndDate().after(gmtCreate)){
                    schoolSettingNewDO = setting;
                    break;
                }
            }
            if (schoolSettingNewDO != null && schoolSettingNewDO.getCourseLevel().equalsIgnoreCase(schoolCourseDO.getCourseLevel()))
                return schoolSettingNewDO;

            schoolSettingNewDOList = schoolSettingNewDAO.getByProviderIdAndLevel(schoolCourseDO.getProviderId(),
                    1,null,null, false);
            for (SchoolSettingNewDO setting : schoolSettingNewDOList){
                if (setting.getStartDate().before(gmtCreate) && setting.getEndDate().after(gmtCreate)){
                    schoolSettingNewDO = setting;
                    break;
                }
            }
            if (schoolSettingNewDO != null)
                return schoolSettingNewDO;
        }
        return null;
    }

    //查询学校对应的课程和校区
    public SchoolInstitutionDTO putSchoolInfo(SchoolInstitutionDTO schoolInstitutionDTO ,int providerId,String providerCode){
        List<SchoolCourseDO> listSchoolCourse = schoolCourseDAO.listSchoolCourse(providerId,providerCode,null,null,
                null, null,null,null, null);
        if (listSchoolCourse.size() > 0){
            List<SchoolCourseDTO> schoolCourseDTOS = new ArrayList<>();
            for (SchoolCourseDO sc : listSchoolCourse){
                SchoolCourseDTO schoolCourseDTO = mapper.map(sc,SchoolCourseDTO.class);
                schoolCourseDTOS.add(schoolCourseDTO);
            }
            schoolInstitutionDTO.setSchoolCourseDTOS(schoolCourseDTOS);
        }

        List<SchoolInstitutionLocationDO> listSchoolInstitutionLocation = schoolInstitutionLocationDAO.listSchoolInstitutionLocation(providerId,providerCode);
        if (listSchoolInstitutionLocation.size() > 0){
            List<SchoolInstitutionLocationDTO> schoolInstitutionLocationDTOS = new ArrayList<>();
            for (SchoolInstitutionLocationDO sil : listSchoolInstitutionLocation){
                SchoolInstitutionLocationDTO schoolInstitutionLocationDTO = mapper.map(sil,SchoolInstitutionLocationDTO.class);
                schoolInstitutionLocationDTOS.add(schoolInstitutionLocationDTO);
            }
            schoolInstitutionDTO.setSchoolInstitutionLocationDTOS(schoolInstitutionLocationDTOS);
        }
        return schoolInstitutionDTO;
    }

    //查询学校settting的合同、setting、历史setting
    public void putAttachmentsSettingInfo(SchoolInstitutionDTO schoolInstitutionDTO){
        //查询合同和备注
        List<SchoolAttachmentsDO> schoolAttachmentslist = schoolAttachmentsDao.listByProviderId(schoolInstitutionDTO.getId());
        if (schoolAttachmentslist != null && schoolAttachmentslist.size() > 0)
            schoolInstitutionDTO.setSchoolAttachments(mapper.map(schoolAttachmentslist.get(0),SchoolAttachmentsDTO.class));

        //查询历史Setting
        List<SchoolSettingNewDO> historySchoolSettingS = schoolSettingNewDAO.list(schoolInstitutionDTO.getId(),true);
        //List<SchoolSettingNewDTO> historySchoolSettingDtos = new ArrayList<>();
        for (SchoolSettingNewDO ssdo : historySchoolSettingS){
            SchoolSettingNewDTO schoolSettingNewDTO = mapper.map(ssdo,SchoolSettingNewDTO.class);
            //if (ssdo.getCourseId() > 0){
            //    SchoolCourseDO courseDO = schoolCourseDAO.schoolCourseById(ssdo.getCourseId());
            //    schoolSettingNewDTO.setCourseName(courseDO != null ? courseDO.getCourseName() : null);
            //}
            schoolInstitutionDTO.getHistorySchoolSettingList().add(schoolSettingNewDTO);
        }

        //查询Setting
		List<SchoolSettingNewDO> schoolSettingS = schoolSettingNewDAO.list(schoolInstitutionDTO.getId(), false);
		if (schoolSettingS != null)
			schoolSettingS.forEach(ssdo -> {
				SchoolSettingNewDTO schoolSettingNewDTO = mapper.map(ssdo, SchoolSettingNewDTO.class);
				if (ssdo.getCourseId() != null && ssdo.getCourseId() > 0) {
					SchoolCourseDO courseDO = schoolCourseDAO.schoolCourseById(ssdo.getCourseId());
					schoolSettingNewDTO.setCourseName(courseDO != null ? courseDO.getCourseName() : null);
				}
				schoolInstitutionDTO.getSchoolSettingList().add(schoolSettingNewDTO);
			});

    }

    @Deprecated
    private void schoolSetting1(int providerId, String courseLevel, Integer courseId,Integer level, Date startDate, Date endDate, String parameters) {
        List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        for(CommissionOrderListDO co : list) {
            SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
            if (schoolSettingNewDO != null){
                parameters = schoolSettingNewDO.getParameters();
                double fee = co.getAmount();//本次收款
                co.setCommission(fee * (Double.parseDouble(parameters.trim()) * 0.01));//佣金
                System.out.println(co.getId() + "学校设置计算:本次收款金额[" + fee + "]*设置参数[" + parameters + "]*0.01=" + co.getCommission());
                updateGST(co,
						schoolSettingNewDO.getRegisterFee() != null ? schoolSettingNewDO.getRegisterFee().doubleValue()
								: 0.00,
						schoolSettingNewDO.getBookFee() != null ? schoolSettingNewDO.getBookFee().doubleValue() : 0.00);
                saveSchoolCalculation(co);
            }
        }
    }

    private void schoolSetting1(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO) {
        schoolSetting1(co, schoolSettingNewDO, true);
    }

    private void schoolSetting1(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO,
                                boolean persistCommissionOrder) {
        //List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        //for(CommissionOrderListDO co : list) {
        //   SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
            if (schoolSettingNewDO != null){
                String parameters = schoolSettingNewDO.getParameters();
                double fee = co.getAmount();//本次收款
                double rate = schoolCommissionRateForPayment(co, Double.parseDouble(parameters.trim()));
                co.setCommission(fee * (rate * 0.01));//佣金
				System.out.println(
						co.getId() + "学校设置计算:本次收款金额[" + fee + "]*计佣比例[" + rate + "]*0.01=" + co.getCommission());
				updateGST(co,
						schoolSettingNewDO.getRegisterFee() != null ? schoolSettingNewDO.getRegisterFee().doubleValue()
								: 0.00,
						schoolSettingNewDO.getBookFee() != null ? schoolSettingNewDO.getBookFee().doubleValue() : 0.00);
				if (persistCommissionOrder)
					saveSchoolCalculation(co);
            }
        //}
    }

    @Deprecated
    private void schoolSetting2(int providerId, String courseLevel,Integer courseId,Integer level,Date startDate, Date endDate, String parameters,
                                double registerFee, double bookFee) {
        if (StringUtil.isEmpty(parameters))
            return;
        String[] _parameters = parameters.split("[|]");
        if (_parameters.length == 1) {
            schoolSetting1(providerId, courseLevel , courseId,level, startDate, endDate, _parameters[0]);
            return;
        }
        double proportion = Double.parseDouble(_parameters[0].trim());
        List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);

        for (int i = 1; i < _parameters.length; i++) {
            String[] _parameter = _parameters[i].split("/");
            if (_parameter.length == 3) {
                int min = Integer.parseInt(_parameter[1].trim());
                int max = Integer.parseInt(_parameter[2].trim());
                if (list.size() >= min && list.size() <= max) {
                    double _fee = Double.parseDouble(_parameter[0]);
                    list.forEach(co -> {
                        SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
                        if (schoolSettingNewDO == null || schoolSettingNewDO.getLevel() == level) {
                            double fee = co.getAmount();
                            co.setCommission(fee * (proportion * 0.01) + _fee);
                            // System.out.print(bs.getId() + " : " + fee + " * ( 1 -
                            // " + proportion + " * 0.01 ) + " + _fee + " = " +
                            // bs.getCommission());
                            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + fee + "]*(设置比例[" + proportion + "]*0.01)+设置金额[" + _fee
                                    + "]=" + co.getCommission());
                            updateGST(co, registerFee, bookFee);
                            saveSchoolCalculation(co);
                        }
                    });
                    break;
                }
            }
        }
    }

    private void schoolSetting2(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO ,int size) {
        schoolSetting2(co, schoolSettingNewDO, size, true);
    }

    private void schoolSetting2(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO ,int size,
                                boolean persistCommissionOrder) {
        if (schoolSettingNewDO == null)
            return;
        int installment = co.getInstallment() > 0 ? co.getInstallment() : 1;
        String parameters = schoolSettingNewDO.getParameters();
        if (StringUtil.isEmpty(parameters))
            return;
        String[] _parameters = parameters.split("[|]");
        if (_parameters.length == 1) {
            schoolSetting1(co, schoolSettingNewDO, persistCommissionOrder);
            return;
        }
        double proportion = Double.parseDouble(_parameters[0].trim());
        //List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);

        for (int i = 1; i < _parameters.length; i++) {
            String[] _parameter = _parameters[i].split("/");
            if (_parameter.length == 3) {
                int min = Integer.parseInt(_parameter[1].trim());
                int max = Integer.parseInt(_parameter[2].trim());
                if (size >= min && size <= max) {
                    double settingAmount = Double.parseDouble(_parameter[0]);
                    double installmentSettingAmount = settingAmount / installment;
                    //list.forEach(co -> {
                    //   SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
                            double fee = co.getAmount();
                            double rate = schoolCommissionRateForPayment(co, proportion);
                            co.setCommission(fee * (rate * 0.01));
                            // System.out.print(bs.getId() + " : " + fee + " * ( 1 -
                            // " + proportion + " * 0.01 ) + " + _fee + " = " +
                            // bs.getCommission());
                            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + fee + "]*(计佣比例[" + rate + "]*0.01)=" + co.getCommission());
                            System.out.println(co.getId() + "分期设置金额=设置金额[" + settingAmount + "]/installment[" + installment + "]=" + installmentSettingAmount);
                            updateGST(co,
                                    schoolSettingNewDO.getRegisterFee() != null ? schoolSettingNewDO.getRegisterFee().doubleValue()
                                            : 0.00,
                                    schoolSettingNewDO.getBookFee() != null ? schoolSettingNewDO.getBookFee().doubleValue() : 0.00,
                                    installmentSettingAmount);
                            if (persistCommissionOrder)
                                saveSchoolCalculation(co);

                    //});
                    break;
                }
            }
        }
    }

    @Deprecated
    private void schoolSetting4(int providerId, String courseLevel,Integer courseId,Integer level, Date startDate, Date endDate, String parameters, double registerFee, double bookFee) {
        if (StringUtil.isEmpty(parameters))
            return;
        String[] _parameters = parameters.split("[|]");
        if (_parameters.length == 1)
            return;
        List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        for (int i = 1; i < _parameters.length; i++) {
            String[] _parameter = _parameters[i].split("/");
            if (_parameter.length == 2) {
                int number = Integer.parseInt(_parameter[1].trim());
                if (list.size() >= number) {
                    double proportion = Double.parseDouble(_parameter[0].trim());
                    list.forEach(co -> {
                        SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
                        if (schoolSettingNewDO == null || schoolSettingNewDO.getLevel() == level) {
                            double fee = co.getAmount();
                            co.setCommission(fee * (proportion * 0.01));
                            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + fee + "]*(设置比例[" + proportion + "]*0.01)="
                                    + co.getCommission());
                            updateGST(co, registerFee, bookFee);
                            saveSchoolCalculation(co);
                        }
                    });
                    break;
                }
            }
        }
    }

    private void schoolSetting4(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO ,int size) {
        schoolSetting4(co, schoolSettingNewDO, size, true);
    }

    private void schoolSetting4(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO ,int size,
                                boolean persistCommissionOrder) {
        if (schoolSettingNewDO == null )
            return;
        String parameters = schoolSettingNewDO.getParameters();
        if (StringUtil.isEmpty(parameters))
            return;
        String[] _parameters = parameters.split("[|]");
        if (_parameters.length == 1)
            return;
        //List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        for (int i = 1; i < _parameters.length; i++) {
            String[] _parameter = _parameters[i].split("/");
            if (_parameter.length == 2) {
                int number = Integer.parseInt(_parameter[1].trim());
                if (size >= number) {
                    double proportion = Double.parseDouble(_parameter[0].trim());
                    //list.forEach(co -> {
                        //SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
                            double fee = co.getAmount();
                            double rate = schoolCommissionRateForPayment(co, proportion);
                            co.setCommission(fee * (rate * 0.01));
                            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + fee + "]*(计佣比例[" + rate + "]*0.01)="
                                    + co.getCommission());
                            updateGST(co,
            						schoolSettingNewDO.getRegisterFee() != null ? schoolSettingNewDO.getRegisterFee().doubleValue()
            								: 0.00,
            						schoolSettingNewDO.getBookFee() != null ? schoolSettingNewDO.getBookFee().doubleValue() : 0.00);
                            if (persistCommissionOrder)
                                saveSchoolCalculation(co);
                    //});
                    break;
                }
            }
        }
    }

    @Deprecated
    private void schoolSetting7(int providerId, String courseLevel,Integer courseId, Integer level,Date startDate, Date endDate, String parameters,
                                double registerFee, double bookFee) {
        List<CommissionOrderListDO> list = commissionOrderDao.listCommissionOrderByCourse(providerId, courseLevel , courseId,startDate, endDate);
        list.forEach(co -> {
//			SubjectSettingDO subjectSettingDo = subjectSettingDao.get(schoolSetting.getId(),
//					schoolSetting.getSchoolName());
//			if (subjectSettingDo != null) {
//				co.setCommission(subjectSettingDo.getPrice());
//				System.out.println(
//						co.getId() + "学校设置计算=学校设置金额[" + subjectSettingDo.getPrice() + "]=" + co.getCommission());
            SchoolSettingNewDO schoolSettingNewDO = returnSetting(co.getCourseId(), co.getGmtCreate());
            if (schoolSettingNewDO == null || schoolSettingNewDO.getLevel() == level) {
                calculateFixedPriceCommission(co, parameters);
                updateGST(co, registerFee, bookFee, 0.00, true);
                saveSchoolCalculation(co);
            }
        });
    }

    private void saveSchoolCalculation(CommissionOrderListDO order) {
        if (order.getPerformanceRatio() < 1)
            commissionOrderDao.updateSchoolShares(order);
        else
            commissionOrderDao.updateCommissionOrder(order);
    }

    private static boolean isFixedPriceSetting(int type) {
        return type == 5 || type == 6 || type == 7;
    }

    private void schoolSettingFixedPrice(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO) {
        schoolSettingFixedPrice(co, schoolSettingNewDO, true);
    }

    private void schoolSettingFixedPrice(CommissionOrderListDO co, SchoolSettingNewDO schoolSettingNewDO,
                                        boolean persistCommissionOrder) {
        if (schoolSettingNewDO == null)
            return;
        calculateFixedPriceCommission(co, schoolSettingNewDO.getParameters());
        updateGST(co,
                schoolSettingNewDO.getRegisterFee() != null ? schoolSettingNewDO.getRegisterFee().doubleValue() : 0.00,
                schoolSettingNewDO.getBookFee() != null ? schoolSettingNewDO.getBookFee().doubleValue() : 0.00,
                0.00, true);
        if (persistCommissionOrder)
            saveSchoolCalculation(co);
    }

    private void calculateFixedPriceCommission(CommissionOrderListDO co, String parameters) {
        if (parameters != null) {
            // 历史记录可能未设置总期数，沿用其他分期规则按一期兜底。
            int installment = co.getInstallment() > 0 ? co.getInstallment() : 1;
            double fixedPrice = Double.parseDouble(parameters.trim());
            co.setCommission(co.getAmount() - fixedPrice / installment);
            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + co.getAmount()
                    + "]-学校设置金额[" + fixedPrice + "]/分期期数[" + installment + "]=" + co.getCommission());
        } else {
            co.setCommission(co.getAmount());
            System.out.println(co.getId() + "学校设置计算=本次收款金额[" + co.getAmount() + "]=" + co.getCommission());
        }
    }

    private void updateGST(CommissionOrderListDO co , double registerFee, double bookFee) {
        updateGST(co, registerFee, bookFee, 0.00);
    }

    private void updateGST(CommissionOrderListDO co, double registerFee, double bookFee, double settingAmount) {
        updateGST(co, registerFee, bookFee, settingAmount, false);
    }

    private void updateGST(CommissionOrderListDO co, double registerFee, double bookFee, double settingAmount,
                           boolean fixedPrice) {
        SubagencyDO subagencyDo = subagencyDao.getSubagencyById(co.getSubagencyId());
        String settingAmountLog = settingAmount != 0 ? "+分期设置金额[" + settingAmount + "]" : "";
        double commissionMultiplier = fixedPrice ? 1.0 : 1.1;
        String commissionMultiplierLog = fixedPrice ? "" : "*1.1";
        // setExpectAmount 预收业绩
        if (subagencyDo != null) {
            if ("AU".equals(subagencyDo.getCountry())) {
                if (co.getInstallmentNum() != 1) {
                    registerFee = 0;
                }
                co.setExpectAmount(co.getCommission() * subagencyDo.getCommissionRate() * commissionMultiplier
                        + settingAmount + registerFee + bookFee);//预收业绩
                System.out.println(co.getId() + "(澳洲)预收业绩=学校设置计算金额[" + co.getCommission() + "]*subagencyRate["
                        + subagencyDo.getCommissionRate() + "]" + commissionMultiplierLog + settingAmountLog + "=" + co.getExpectAmount());
            } else {
                co.setExpectAmount(co.getCommission() * subagencyDo.getCommissionRate() + settingAmount);
                System.out.println(co.getId() + "(非澳洲)预收业绩=学校设置计算金额[" + co.getCommission() + "]*subagencyRate["
                        + subagencyDo.getCommissionRate() + "]" + settingAmountLog + "=" + co.getExpectAmount());
            }
        } else {
            co.setExpectAmount(co.getCommission() * commissionMultiplier + settingAmount);
            System.out.println(co.getId() + "预收业绩=学校设置计算金额[" + co.getCommission() + "]"
                    + commissionMultiplierLog + settingAmountLog + "=" + co.getExpectAmount());
        }
        double expectAmount = co.getSureExpectAmount() > 0 ? co.getSureExpectAmount() : co.getExpectAmount();
        System.out.println(co.getId() + "确认预收业绩=" + co.getSureExpectAmount());
        // setGST DeductGst
        if (subagencyDo != null && "AU".equals(subagencyDo.getCountry())) {
            co.setGst(expectAmount / 11);
            System.out.println(co.getId() + "GST=预收业绩[" + expectAmount + "]/11=" + co.getGst());
            co.setDeductGst(expectAmount - co.getGst());
            System.out.println(co.getId() + "(澳洲)DeductGST=预收业绩[" + expectAmount + "]-GST[" + co.getGst() + "]="
                    + co.getDeductGst());
        } else {
            co.setDeductGst(expectAmount);
            System.out.println(co.getId() + "(非澳洲)DeductGST=预收业绩[" + expectAmount + "]=" + co.getDeductGst());
        }
        // setBonus 月奖
        if (!BaseCommissionOrderController.CommissionStateEnum.YJY.toString().equalsIgnoreCase(co.getCommissionState())) {
            co.setBonus(co.getDeductGst() * 0.1);
            System.out.println(co.getId() + "月奖=DeductGST[" + co.getDeductGst() + "]*0.1=" + co.getBonus());
        }
    }

    private double schoolCommissionRateForPayment(CommissionOrderListDO order, double configuredRate) {
        if (order.getInstallment() <= 1) {
            return configuredRate;
        }
        SchoolCourseDO course = schoolCourseDAO.schoolCourseById(order.getCourseId());
        String providerCode = course == null ? null : course.getProviderCode();
        if ("02450B".equalsIgnoreCase(providerCode) || "03430J".equalsIgnoreCase(providerCode)) {
            return configuredRate - 5;
        }
        return configuredRate;
    }
    
	private String getSchoolSettingString(SchoolSettingNewDO schoolSettingNewDo) {
		if (ObjectUtil.isNull(schoolSettingNewDo))
			return "";
		String dataStr = "";
		if (ObjectUtil.isNotNull(schoolSettingNewDo.getStartDate())
				&& ObjectUtil.isNotNull(schoolSettingNewDo.getEndDate()))
			dataStr += "开始/截至时间:" + formatter.format(schoolSettingNewDo.getStartDate()) + "-"
					+ formatter.format(schoolSettingNewDo.getEndDate()) + "; ";
		String fj = "附加规则:";
		if (schoolSettingNewDo.isFirstRegister())
			fj += "首次注册费:$" + schoolSettingNewDo.getRegisterFee() + ", ";
		if (schoolSettingNewDo.isFirstBook())
			fj += "首次书本费:$" + schoolSettingNewDo.getBookFee() + ", ";
		if (schoolSettingNewDo.getType() == 1)
			return StringUtil.merge(dataStr, "固定比例:", schoolSettingNewDo.getParameters(), "%; ", fj, "; ");
		if (schoolSettingNewDo.getType() == 2) {
			String text = "";
			if (StringUtil.isNotEmpty(schoolSettingNewDo.getParameters())) {
				String[] parameters = schoolSettingNewDo.getParameters().split("[|]");
				if (parameters.length > 0 && StringUtil.isNotEmpty(parameters[0]))
					text += "成本占原价比例:" + parameters[0] + "%";
				if (parameters.length > 1 && StringUtil.isNotEmpty(parameters[1])) {
					String[] rule1 = parameters[1].split("/");
					if (!StringUtil.orIsEmpty(rule1[0], rule1[1], rule1[2]))
						text += ",从" + rule1[1] + "人到" + rule1[2] + "人每人补贴:$" + rule1[0];
				}
				if (parameters.length > 2 && StringUtil.isNotEmpty(parameters[2])) {
					String[] rule2 = parameters[2].split("/");
					if (!StringUtil.orIsEmpty(rule2[0], rule2[1], rule2[2]))
						text += ",从" + rule2[1] + "人到" + rule2[2] + "人每人补贴:$" + rule2[0];
				}
				if (parameters.length > 3 && StringUtil.isNotEmpty(parameters[3])) {
					String[] rule3 = parameters[3].split("/");
					if (!StringUtil.orIsEmpty(rule3[0], rule3[1], rule3[2]))
						text += ",从" + rule3[1] + "人到" + rule3[2] + "人每人补贴:$" + rule3[0];
				}
				if (parameters.length > 4 && StringUtil.isNotEmpty(parameters[4])) {
					String[] rule4 = parameters[4].split("/");
					if (!StringUtil.orIsEmpty(rule4[0], rule4[1], rule4[2]))
						text += ",从" + rule4[1] + "人到" + rule4[2] + "人每人补贴:$" + rule4[0];
				}
			}
			return StringUtil.merge(dataStr, text, "; ", fj, "; ");
		}
		if (schoolSettingNewDo.getType() == 4) {
			String text = "";
			if (StringUtil.isNotEmpty(schoolSettingNewDo.getParameters())) {
				String[] parameters = schoolSettingNewDo.getParameters().split("[|]");
				if (parameters.length > 1 && StringUtil.isNotEmpty(parameters[1])) {
					String[] rule1 = parameters[1].split("/");
					if (!StringUtil.orIsEmpty(rule1[0], rule1[1]))
						text += "总数达到" + rule1[1] + "人成本比例" + rule1[0] + "%";
				}
				if (parameters.length > 2 && StringUtil.isNotEmpty(parameters[2])) {
					String[] rule2 = parameters[2].split("/");
					if (!StringUtil.orIsEmpty(rule2[0], rule2[1]))
						text += ",总数达到" + rule2[1] + "人成本比例" + rule2[0] + "%";
				}
				if (parameters.length > 3 && StringUtil.isNotEmpty(parameters[3])) {
					String[] rule3 = parameters[3].split("/");
					if (!StringUtil.orIsEmpty(rule3[0], rule3[1]))
						text += ",总数达到" + rule3[1] + "人成本比例" + rule3[0] + "%";
				}
				if (parameters.length > 4 && StringUtil.isNotEmpty(parameters[4])) {
					String[] rule4 = parameters[4].split("/");
					if (!StringUtil.orIsEmpty(rule4[0], rule4[1]))
						text += ",总数达到" + rule4[1] + "人成本比例" + rule4[0] + "%";
				}
			}
			return StringUtil.merge(dataStr, text, "; ", fj, "; ");
		}
		if (schoolSettingNewDo.getType() == 7)
			return StringUtil.merge(dataStr, "固定底价:", schoolSettingNewDo.getParameters(), "; ", fj, "; ");
		return "";
	}
}
