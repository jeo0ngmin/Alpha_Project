-- 약 성분(허가정보의 원료성분)을 함께 보관한다.
ALTER TABLE drug_info ADD COLUMN ingredients TEXT;
-- 지금까지 보관한 설명에는 성분이 없으므로 지우고 다시 받게 한다 (보관용 자료라 지워도 된다).
DELETE FROM drug_info;
