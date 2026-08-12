-- 添加 AI 智能助手菜单到系统管理下
INSERT INTO `sys_menu` (`id`, `code`, `name`, `title`, `icon`, `component_type`, `component`, `request_param`, `parent_id`, `path`, `no_cache`, `display`, `hidden`, `permission`, `is_special`, `available`, `description`, `create_by`, `create_by_id`, `create_time`, `update_by`, `update_by_id`, `update_time`)
VALUES ('1000016', '1000016', 'AiAssistant', 'AI 智能助手', 'robot', 0, '/ai/chat/index', NULL, '1000', '/ai', 0, 1, 0, 'ai:chat:query', 1, 1, '', '系统管理员', '1', NOW(), '系统管理员', '1', NOW());
