output "public_ip" {
  description = "Public address of the machine: point your DNS record here."
  value       = oci_core_instance.k3s.public_ip
}

output "ssh" {
  description = "Command to log in."
  value       = "ssh ubuntu@${oci_core_instance.k3s.public_ip}"
}

output "kubernetes_api_tunnel" {
  description = "Opens the Kubernetes API on localhost:6443 through SSH (the port is not public)."
  value       = "ssh -N -L 6443:127.0.0.1:6443 ubuntu@${oci_core_instance.k3s.public_ip}"
}

output "backup_bucket" {
  description = "Bucket that receives the database backups."
  value       = oci_objectstorage_bucket.backups.name
}

output "backup_upload_url" {
  description = "Write-only URL for the backups: BACKUP_UPLOAD_URL in the cluster's secrets. Show it with: terraform output -raw backup_upload_url"
  value       = oci_objectstorage_preauthrequest.backup_upload.full_path
  sensitive   = true
}

output "backup_upload_url_expires" {
  description = "When the backup upload URL stops working."
  value       = oci_objectstorage_preauthrequest.backup_upload.time_expires
}
